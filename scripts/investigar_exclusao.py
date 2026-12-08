#!/usr/bin/env python3
"""Medições reais HTTP/PostgreSQL com registros próprios e descartáveis.
Não executa o APK nem mede sua interface; requer aparelho real para essa etapa.
"""
import argparse,ctypes,ctypes.util,json,re,time,threading,urllib.request,urllib.error,uuid,hashlib
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'tmp/investigacao_exclusao';OUT.mkdir(parents=True,exist_ok=True)
PQ=ctypes.CDLL(ctypes.util.find_library('pq'))
for name,args,res in [('PQconnectdb',[ctypes.c_char_p],ctypes.c_void_p),('PQstatus',[ctypes.c_void_p],ctypes.c_int),('PQexec',[ctypes.c_void_p,ctypes.c_char_p],ctypes.c_void_p),('PQresultStatus',[ctypes.c_void_p],ctypes.c_int),('PQntuples',[ctypes.c_void_p],ctypes.c_int),('PQnfields',[ctypes.c_void_p],ctypes.c_int),('PQfname',[ctypes.c_void_p,ctypes.c_int],ctypes.c_char_p),('PQgetvalue',[ctypes.c_void_p,ctypes.c_int,ctypes.c_int],ctypes.c_char_p),('PQerrorMessage',[ctypes.c_void_p],ctypes.c_char_p),('PQresultErrorMessage',[ctypes.c_void_p],ctypes.c_char_p),('PQclear',[ctypes.c_void_p],None),('PQfinish',[ctypes.c_void_p],None)]:
 f=getattr(PQ,name);f.argtypes=args;f.restype=res
class DB:
 def __init__(self):
  self.c=PQ.PQconnectdb(b'host=127.0.0.1 port=5545 user=duda dbname=lineup_gravacao application_name=lineup-probe-monitor connect_timeout=5')
  if PQ.PQstatus(self.c)!=0:raise RuntimeError(PQ.PQerrorMessage(self.c).decode())
 def q(self,sql):
  r=PQ.PQexec(self.c,sql.encode())
  try:
   if PQ.PQresultStatus(r) not in (1,2):raise RuntimeError(PQ.PQresultErrorMessage(r).decode())
   keys=[PQ.PQfname(r,j).decode() for j in range(PQ.PQnfields(r))]
   return [{k:PQ.PQgetvalue(r,i,j).decode() for j,k in enumerate(keys)} for i in range(PQ.PQntuples(r))]
  finally:PQ.PQclear(r)
 def close(self):PQ.PQfinish(self.c)
def literal(v):return "'"+str(v).replace("'","''")+"'"
LAST_HEADERS={}
def request(method,path,payload=None):
 global LAST_HEADERS
 req=urllib.request.Request('http://127.0.0.1:8080/api/port/'+path,data=None if payload is None else json.dumps(payload).encode(),headers={'Content-Type':'application/json','X-Lineup-Probe':'TC-03.04-TC-02.04'},method=method)
 start=time.perf_counter_ns()
 try:
  with urllib.request.urlopen(req,timeout=60) as res:status=res.status;LAST_HEADERS=dict(res.headers);body=res.read()
 except urllib.error.HTTPError as e:status=e.code;LAST_HEADERS=dict(e.headers);body=e.read()
 return status,body.decode(),(time.perf_counter_ns()-start)/1e6
PGLOG=ROOT/'.runtime/gravacao/postgres.log';HTTPLOG=ROOT/'LineupBackend/logs/http_requests.log'
def monitor(stop,samples,ready):
 db=DB();ready.set()
 try:
  while not stop.is_set():
   rows=db.q("SELECT pid,wait_event_type,wait_event,pg_blocking_pids(pid)::text AS blockers,left(query,800) AS query FROM pg_stat_activity WHERE application_name='lineup-exclusao-diagnostico' AND state <> 'idle'")
   samples.append({'t_ns':time.perf_counter_ns(),'rows':rows});stop.wait(.025)
 finally:db.close()
def readtail(p,offset):
 with p.open('rb') as f:f.seek(offset);return f.read().decode(errors='replace')
def measure(name,path,lock=None,release_after=1.5):
 offsets={p:p.stat().st_size for p in [PGLOG,HTTPLOG]};stop=threading.Event();ready=threading.Event();samples=[]
 t=threading.Thread(target=monitor,args=(stop,samples,ready));t.start();ready.wait()
 if lock:
  def release():time.sleep(release_after);lock.q('ROLLBACK');lock.close()
  releaser=threading.Thread(target=release);releaser.start()
 try:status,body,elapsed=request('DELETE',path)
 finally:stop.set();t.join()
 if lock:releaser.join()
 time.sleep(.08)
 pg=readtail(PGLOG,offsets[PGLOG]);http=readtail(HTTPLOG,offsets[HTTPLOG])
 durations=[float(x) for x in re.findall(r'duration: ([\d.]+) ms',pg)]
 sql=[m.group(1).strip() for m in re.finditer(r'duration: [\d.]+ ms\s+(?:execute [^:]+:|statement:) (.+)',pg)]
 waits=[{'t_ns':s['t_ns'],**r} for s in samples for r in s['rows'] if r['wait_event_type']=='Lock']
 match=re.search(r'ID Requisição\s*:\s*(\S+).*?(?:Duração Total|Processamento HTTP)\s*:\s*(\d+) ms.*?Método HTTP\s*:\s*DELETE\s*\nURI\s*:\s*/api/port/'+re.escape(path),http,re.S)
 result={'name':name,'path':path,'status':status,'http_client_ms':elapsed,'pg_sum_parse_bind_execute_ms':sum(durations),'pg_executions':sql,'pg_log_entries':len(durations),'lock_samples':len(waits),'blockers':sorted(set(r['blockers'] for r in waits)),'http_log_request_id':match.group(1) if match else None,'old_filter_ms':int(match.group(2)) if match else None,'response':body}
 result['response_headers']=dict(LAST_HEADERS)
 request_id=LAST_HEADERS.get('X-Request-Id')
 metrics=re.search(r'METRICAS_HTTP id='+re.escape(request_id or 'missing')+r' (.+)',http)
 result['server_phases_ms']={k:float(v) for k,v in re.findall(r'(\w+)=([\d.]+)',metrics.group(1))} if metrics else {}
 executes=re.findall(r'duration: ([\d.]+) ms\s+(?:execute [^:]+:|statement:) (.+)',pg)
 result['pg_execute_ms']=sum(float(ms) for ms,sql in executes)
 result['pg_delete_ms']=sum(float(ms) for ms,sql in executes if sql.lower().startswith('delete'))
 result['pg_commit_ms']=sum(float(ms) for ms,sql in executes if sql=='COMMIT')
 (OUT/(name+'_postgres.log')).write_text(pg);(OUT/(name+'_http.log')).write_text(http);(OUT/(name+'_activity.json')).write_text(json.dumps(samples,indent=2));(OUT/(name+'.json')).write_text(json.dumps(result,indent=2))
 print(json.dumps(result,ensure_ascii=False),flush=True);return result

def fingerprint(db):
 result={}
 for r in db.q("SELECT tablename FROM pg_tables WHERE schemaname='public' ORDER BY tablename"):
  table=r['tablename'];identifier='"'+table.replace('"','""')+'"'
  rows=db.q(f"SELECT row_to_json(t)::text AS row FROM {identifier} t ORDER BY row_to_json(t)::text")
  result[table]={'rows':len(rows),'sha256':hashlib.sha256('\n'.join(r['row'] for r in rows).encode()).hexdigest()}
 return result

def main():
 parser=argparse.ArgumentParser();parser.add_argument('phase');args=parser.parse_args();phase=args.phase;db=DB()
 assert db.q("SELECT 1 FROM pg_stat_activity WHERE application_name='lineup-exclusao-diagnostico'"), 'Inicie o backend com LINEUP_SQL_DIAGNOSTICS=1; sem isso não há tempo SQL por requisição.'
 state=fingerprint(db);(OUT/(phase+'_fingerprint_antes.json')).write_text(json.dumps(state,indent=2))
 nonce=uuid.uuid4().hex[:7];owned={'vessels':[],'berths':[]};results=[]
 def vessel(i):
  # Namespace exclusivo desta execução; o POST recusa qualquer colisão prévia.
  imo='IMO-'+str(9900000+i);name='QAEX-'+nonce+'-'+str(i)
  assert not db.q('SELECT 1 FROM registered_vessels WHERE imo_code='+literal(imo)),imo
  payload={'imoCode':imo,'shipName':name,'vesselClass':'Panamax','maxDraftMeters':'14.2m','defaultTonnage':68500,'defaultUnloadProduct':'Trigo Importação','defaultLoadProduct':'Soja em Grãos (Exportação)'}
  status,body,_=request('POST','vessels',payload);assert status==201,(status,body)
  owned['vessels'].append(imo);return imo,name
 try:
  for i in range(601,606):
   imo,_=vessel(i);result=measure(phase+'_navio_'+str(i),'vessels/'+imo);results.append(result);assert result['status']==204
  imo,_=vessel(606);lock=DB();lock.q('BEGIN');lock.q('SELECT 1 FROM registered_vessels WHERE imo_code='+literal(imo)+' FOR UPDATE')
  result=measure(phase+'_navio_lock','vessels/'+imo,lock);results.append(result);assert result['status']==204
  imo,_=vessel(607);db.q('BEGIN')
  plan=db.q('EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) DELETE FROM registered_vessels WHERE imo_code='+literal(imo));db.q('ROLLBACK');(OUT/(phase+'_explain.json')).write_text(json.dumps(plan,indent=2))
  results.append(measure(phase+'_navio_explain_cleanup','vessels/'+imo))
  imo,name=vessel(608);bid='QAEX-'+nonce;assert not db.q('SELECT 1 FROM berths WHERE id='+literal(bid))
  status,body,_=request('POST','berths',{'id':bid,'name':'Berço descartável '+nonce,'sectorName':'QAEX','maxDraft':'15.0m','category':'SOLID_VEG'});assert status==201,(status,body);owned['berths'].append(bid)
  children=[]
  for start in (2.,4.):
   status,body,_=request('POST','schedules',{'berthId':bid,'shipName':name,'unloadingProduct':'Nenhum (Lastro)','loadingProduct':'Soja em Grãos (Exportação)','tonnage':36000,'startDay':start,'endDay':start+1,'status':'Programado'});assert status==201,(status,body);children.append(json.loads(body)['id'])
  before=db.q('SELECT id FROM ship_schedules WHERE berth_id='+literal(bid));assert len(before)==2
  result=measure(phase+'_berco_cascata','berths/'+bid);results.append(result);assert result['status']==204
  assert not db.q('SELECT id FROM ship_schedules WHERE berth_id='+literal(bid));assert not db.q('SELECT id FROM berths WHERE id='+literal(bid))
  assert len(db.q('SELECT imo_code FROM registered_vessels WHERE imo_code='+literal(imo)))==1,'Berço não deve excluir cadastro do navio'
  (OUT/(phase+'_cascata.json')).write_text(json.dumps({'berth':bid,'children_deleted':children,'vessel_preserved':imo},indent=2))
 finally:
  # Só remove os IDs cujo POST desta execução foi confirmado. Nunca utiliza os IDs do roteiro.
  for bid in owned['berths']:
   if db.q('SELECT id FROM berths WHERE id='+literal(bid)):request('DELETE','berths/'+bid)
  for imo in owned['vessels']:
   if db.q('SELECT imo_code FROM registered_vessels WHERE imo_code='+literal(imo)):request('DELETE','vessels/'+imo)
  final=fingerprint(db);(OUT/(phase+'_fingerprint_depois.json')).write_text(json.dumps(final,indent=2));db.close()
  assert state==final,'Dados de gravação divergiram: compare os fingerprints; não restaurar automaticamente.'
 (OUT/(phase+'_resultados.json')).write_text(json.dumps(results,indent=2));print('Fingerprints idênticos em todas as tabelas; registros da gravação preservados.',flush=True)
if __name__=='__main__':main()
