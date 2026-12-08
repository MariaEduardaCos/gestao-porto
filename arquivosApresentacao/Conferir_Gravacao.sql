-- Consultas somente de leitura no banco exclusivo da gravação.
-- psql -h localhost -p 5545 -U duda -d lineup_gravacao -f arquivosApresentacao/Conferir_Gravacao.sql
SELECT berth_id, ship_name, tonnage, start_day, end_day, status
FROM ship_schedules WHERE ship_name = 'MV Roteiro Santos';
SELECT locomotive_code, prefix, model_power FROM locomotives WHERE locomotive_code = 'LOC-9999';
SELECT wagon_code, locomotive_code, product, capacity FROM wagons WHERE wagon_code = 'HPT-9999-002';
SELECT allocation_id, locomotive_code, position_order, wagon_code FROM wagon_allocations WHERE wagon_code = 'HPT-9900-010';
SELECT arrival_id, start_time, end_time, status FROM locomotive_arrivals WHERE arrival_id IN ('ARR-103','ARR-107');
SELECT truck_code, plate_and_fleet, carrier_name FROM registered_trucks WHERE plate_and_fleet LIKE 'MRA-4D26%';
SELECT truck_id, line_number, plate_and_fleet, start_slot, end_slot FROM truck_schedules
WHERE plate_and_fleet LIKE 'MRA-4D26%' AND line_number = 180;
