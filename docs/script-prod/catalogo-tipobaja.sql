-- BASE: portal (JDBC), esquema BIOMETRICO. NO es ORDS.
-- Solo lectura. Buscar que significa BIO_EMPLEADO.TIPOBAJA (p. ej. 'Z4') y los demas codigos.
-- Pista: existe la secuencia SEQ_BIO_MOTIVO_BAJA, asi que probablemente hay una tabla de motivos de baja.

-- 1) Tablas cuyo nombre habla de baja o motivo
SELECT OWNER, TABLE_NAME
  FROM ALL_TABLES
 WHERE OWNER = 'BIOMETRICO'
   AND (TABLE_NAME LIKE '%BAJA%' OR TABLE_NAME LIKE '%MOTIVO%')
 ORDER BY TABLE_NAME;

-- 2) Columnas de esas tablas (para ver cual tiene la clave tipo 'Z4' y cual la descripcion)
SELECT TABLE_NAME, COLUMN_NAME, DATA_TYPE, DATA_LENGTH
  FROM ALL_TAB_COLUMNS
 WHERE OWNER = 'BIOMETRICO'
   AND (TABLE_NAME LIKE '%BAJA%' OR TABLE_NAME LIKE '%MOTIVO%')
 ORDER BY TABLE_NAME, COLUMN_ID;

-- 3) Codigos que de verdad aparecen en los empleados, con cuantos y con que estatus
SELECT NVL(TRIM(TIPOBAJA), '(vacio)') AS tipobaja,
       TRIM(TO_CHAR(EMP_STATUS))      AS emp_status,
       COUNT(*)                       AS renglones
  FROM BIO_EMPLEADO
 GROUP BY NVL(TRIM(TIPOBAJA), '(vacio)'), TRIM(TO_CHAR(EMP_STATUS))
 ORDER BY 1, 2;

-- 4) Si la consulta 1 devuelve BIO_MOTIVO_BAJA, ver su contenido (quitar el comentario):
-- SELECT * FROM BIO_MOTIVO_BAJA;
