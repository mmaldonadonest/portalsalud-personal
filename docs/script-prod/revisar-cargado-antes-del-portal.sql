-- =============================================================================
-- LO CARGADO DESDE INICIO DE ANIO HASTA ANTES DEL PORTAL, CON SU NSS (30-oct-2026)
--
-- BASE: BIOMETRICO de produccion (base del portal). SOLO LECTURA. Lo corre el usuario, con F5.
-- SALIDA: C:\miguel\cargado-antes-del-portal.txt
--
-- Periodo: 01-ene-2026 al dia anterior a v_corte. El corte es el 01-ago-2026, el mismo inicio que la
--   seccion "guardado en el portal" del HTML. Si la liberacion de health.onestcloud.mx fue otro dia,
--   cambiar la fecha en el bloque DEFINE de abajo.
--
-- Que trae (una linea por registro, separada por |):
--   H|...  lo cargado ANTES del corte: archivos que subio el PHP (migrados, BUSINESS_KEY legacy-<id>,
--          con su fecha real de subida) y lo que haya en consultas, incapacidades, accidentes,
--          antidoping, maternidad y restricciones con fecha en el periodo.
--   D|...  archivos que el PHP siguio subiendo DESPUES del corte (convivencia PHP / portal).
-- Columnas: TIPO|MODULO|FECHA|NSS|NOMBRE|PREDIO|CUENTA|ESTATUS|DETALLE|CAPTURO
-- =============================================================================
DEFINE v_corte = "DATE '2026-08-01'"
SET LINESIZE 2000
SET PAGESIZE 0
SET HEADING OFF
SET FEEDBACK OFF
SET TRIMSPOOL ON
SET VERIFY OFF
SPOOL C:\miguel\cargado-antes-del-portal.txt

WITH g AS (
  SELECT CASE WHEN DATE_UPLOAD < &v_corte THEN 'H' ELSE 'D' END TIPO,
         'ARCHIVO PHP' MODULO, DATE_UPLOAD F, TRIM(NSS) NSS,
         CASE WHEN FILE_TYPE IN ('examen_medico', 'laboratorio', 'nota_medica', 'nota_incapacidad')
              THEN FILE_TYPE ELSE 'adjunto de consulta' END
         || ' / ' || ORIGINAL_NAME || CASE WHEN STATUS <> 'ACTIVE' THEN ' / ' || STATUS END DETALLE,
         NULL CAPTURO
    FROM SERV_MED_FS_FILE
   WHERE BUSINESS_KEY LIKE 'legacy-%'
  UNION ALL
  SELECT 'H', 'CONSULTA', FECHA, TRIM(NSS),
         TIPO_CONSULTA || ' / ' || CAUSA || ' / ' || SUBSTR(MOTIVO_CONSULTA, 1, 60), NOMBRE_USUARIO
    FROM TBL_SERV_CONSULTA_MEDICA WHERE FECHA < &v_corte
  UNION ALL
  SELECT 'H', 'INCAPACIDAD', FECHA_REGISTRO, TRIM(NSS),
         'Folio ' || FOLIO_INCAPACIDAD || ' / ' || RAMO || ' / ' || RUBRO || ' / inicio ' || FECHA_INICIO
         || ' / ' || DIAS_AUTORIZADOS || ' dias', NOMBRE_USUARIO
    FROM TBL_SERV_INCAPACIDAD_MEDICA WHERE FECHA_REGISTRO < &v_corte
  UNION ALL
  SELECT 'H', 'ACCIDENTE', FECHA_REGISTRO, TRIM(NSS),
         TIPO_RIESGO || ' / accidente ' || TO_CHAR(FECHA_ACCIDENTE, 'YYYY-MM-DD'), ID_USUARIO
    FROM SERV_MED_ACCIDENTE WHERE FECHA_REGISTRO < &v_corte
  UNION ALL
  SELECT 'H', 'ANTIDOPING', FECHA_REGISTRO, TRIM(NSS), TIPO_PRUEBA || ' / ' || RESULTADO, NULL
    FROM SERV_MED_ANTIDOPING_RESULTADO WHERE FECHA_REGISTRO < &v_corte
  UNION ALL
  SELECT 'H', 'MATERNIDAD', FECHA_REGISTRO, TRIM(NSS), ESTATUS, NULL
    FROM SERV_MED_MATERNIDAD_SEGUIMIENTO WHERE FECHA_REGISTRO < &v_corte
  UNION ALL
  SELECT 'H', 'RESTRICCION', FECHA_REGISTRO, TRIM(NSS), TO_CHAR(FECHA_INICIO, 'YYYY-MM-DD'), NULL
    FROM SERV_MED_RESTRICCION_ASIGNADA WHERE FECHA_REGISTRO < &v_corte
),
est AS (
  SELECT TRIM(EMP_NSS) NSS, MAX(CASE WHEN TO_CHAR(EMP_STATUS) = '0' THEN 1 ELSE 0 END) ACTIVO
    FROM BIO_EMPLEADO GROUP BY TRIM(EMP_NSS)
)
SELECT g.TIPO || '|' || g.MODULO
       || '|' || TO_CHAR(g.F, 'YYYY-MM-DD HH24:MI')
       || '|' || g.NSS
       || '|' || REPLACE(emp.NOMBRE, '|', '/')
       || '|' || REPLACE(emp.PREDIO, '|', '/')
       || '|' || REPLACE(emp.CUENTA, '|', '/')
       || '|' || CASE WHEN est.NSS IS NOT NULL AND est.ACTIVO = 1 THEN 'ACTIVO'
                      WHEN est.NSS IS NOT NULL THEN 'BAJA'
                      WHEN EXISTS (SELECT 1 FROM SERV_MED_EXAMEN_SOLICITUD s WHERE TRIM(s.NSS) = g.NSS) THEN 'CANDIDATO OCR'
                      ELSE 'NO EXISTE' END
       || '|' || REPLACE(REPLACE(REPLACE(g.DETALLE, '|', '/'), CHR(10), ' '), CHR(13), ' ')
       || '|' || REPLACE(g.CAPTURO, '|', '/')
  FROM g
  LEFT JOIN SERV_MED_V_EMPLEADO emp ON emp.NSS = g.NSS
  LEFT JOIN est ON est.NSS = g.NSS
 WHERE g.F >= DATE '2026-01-01'
 ORDER BY g.TIPO DESC, g.MODULO, g.F;

SPOOL OFF
SET PAGESIZE 50000
SET HEADING ON
SET FEEDBACK ON
UNDEFINE v_corte
