#!/usr/bin/env python3
"""Confere o cenário inicial do roteiro com GETs. Não altera registros.

Execute ANTES de iniciar a sequência, com o servidor ativo:
  python3 arquivosApresentacao/verificar_cenario_gravacao.py
  python3 arquivosApresentacao/verificar_cenario_gravacao.py --url http://localhost:8080

O script consulta o computador em que é executado. O endereço 10.0.2.2
é próprio do emulador Android; no terminal do servidor, use localhost.
As consultas podem gerar logs HTTP no servidor. Não executa os 46 testes.
"""
import argparse
import json
import sys
import urllib.request
import urllib.error


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--url', default='http://localhost:8080')
    args = parser.parse_args()
    base = args.url.rstrip('/')
    if not base.startswith(('http://', 'https://')):
        parser.error('Informe uma URL HTTP ou HTTPS.')
    warnings = []

    def check(ok, text):
        print(('OK    ' if ok else 'REVER ') + text)
        if not ok:
            warnings.append(text)

    def get(path):
        request = urllib.request.Request(base + path, method='GET', headers={'Accept': 'application/json'})
        with urllib.request.urlopen(request, timeout=8) as response:
            return json.load(response)

    try:
        # Estes endpoints fazem consultas de catálogo. Não chama /pera/state,
        # cujo servidor pode gerar composições automaticamente se a data não existir.
        berths = get('/api/port/berths')
        vessels = get('/api/port/vessels')
        tide = get('/api/port/tides/active')
        branches = get('/api/rail/branches')
        locos = get('/api/rail/locomotives')
        wagons = get('/api/rail/wagons')
        allocations = get('/api/rail/allocations')
        highway = get('/api/highway/summary')
        dock = get('/api/highway/lines/180')
        trucks = get('/api/highway/trucks')
        cargos = get('/api/highway/cargos')

        print('Conferência ANTES do ensaio - ' + base)
        check(len(berths) == 60, f'{len(berths)} berços; o início do roteiro espera 60.')
        check(highway.get('totalLines') == 180, '180 docas na API.')
        for code in ('SV-99', 'SV-98', 'SV-97'):
            check(not any(b.get('id') == code for b in berths), f'{code} livre para criar durante a sequência.')
        for code in ('IMO-9899001', 'IMO-9899002'):
            check(not any(v.get('imoCode') == code for v in vessels), f'{code} livre para cadastro.')
        check(any(v.get('shipName') == 'MV Ocean Pioneer' for v in vessels), 'MV Ocean Pioneer disponível no catálogo.')
        check('Novembro' in str(tide.get('monthLabel', '')) and '2026' in str(tide.get('monthLabel', '')),
              'Tábua ativa Novembro / 2026.')
        readings = tide.get('measurements', [])
        check(len(readings) == 1440, 'Tábua ativa com 1.440 medições.')
        check({r['dayNumber'] for r in readings if not r.get('highTide', True)} == {11, 12, 15, 16, 23, 24, 30},
              'Dias BAIXA iguais ao CSV original de novembro.')
        for code in ('LOC-9042 (RUMO-MT-01)', 'LOC-7710 (MRS-CR-02)', 'LOC-8815 (RUMO-GO-03)'):
            check(any(x.get('locomotiveCode') == code for x in locos), 'Locomotiva remota ' + code)
        check(not any(x.get('locomotiveCode') == 'LOC-9999' for x in locos), 'LOC-9999 livre para cadastro.')
        ramo = next((x for x in branches if x.get('code') == 'RAMAL-01 (AMV-12)'), {})
        check(ramo.get('capacityCarsPerDay') == 420, 'Moega T39 remota com capacidade de 420 vagões/dia.')
        for code in ('HPT-9999-001', 'HPT-9999-002', 'HPT-9900-010'):
            check(not any(x.get('wagonCode') == code for x in wagons), code + ' livre para cadastro.')
        count = sum(a.get('locomotiveCode') == 'LOC-9042 (RUMO-MT-01)' for a in allocations)
        check(count == 3, f'LOC-9042 com {count} alocações iniciais; posição 4 pressupõe três.')
        start, end = (30 - 1) * 96 + 33, (30 - 1) * 96 + 40
        overlaps = [t for t in dock.get('trucks', []) if int(t['startSlot']) < end and int(t['endSlot']) > start]
        check(not overlaps, 'Doca 180, Dia 30, 08:15-10:00 livre (slots mensais 2817-2824).')
        if overlaps:
            print('      Conflitos: ' + ', '.join(str(t.get('truckId')) for t in overlaps))
        for plate in ('MRA-4D26', 'MRA-4D27'):
            check(not any(str(t.get('plateAndFleet', '')).split('•')[0].strip() == plate for t in trucks),
                  plate + ' livre para cadastro.')
        container = next((c for c in cargos if c.get('cargoCode') == 'RDC-06'), {})
        check(container.get('productName') == "Contêiner Dry 40' (Café)" and
              '7 slots' in str(container.get('defaultStayDuration', '')),
              "RDC-06, Contêiner Dry 40' (Café), sete slots.")
    except (urllib.error.URLError, TimeoutError, OSError) as exc:
        print('SEM CONFERÊNCIA ONLINE: ' + str(exc))
        print('Confira o backend, a URL e o acesso de rede; execute novamente. Nenhum cadastro foi alterado.')
        return 2
    except (KeyError, TypeError, ValueError) as exc:
        print('RESPOSTA DIFERENTE DO CONTRATO ESPERADO: ' + str(exc))
        print('Revise a versão da API. Nenhum cadastro foi alterado.')
        return 2
    print(f'\nConcluído com {len(warnings)} item(ns) para rever.')
    print('Isso confere dados iniciais; não substitui a execução visual dos 46 casos no Android.')
    return 1 if warnings else 0


if __name__ == '__main__':
    sys.exit(main())
