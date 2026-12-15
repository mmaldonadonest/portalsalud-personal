-- =============================================================================
-- LO GUARDADO DESDE QUE ESTA EL PORTAL (ago-oct 2026), RENGLON POR RENGLON CON SU NSS (30-oct-2026)
--
-- BASE: BIOMETRICO de produccion (base del portal). SOLO LECTURA. Lo corre el usuario, con F5.
-- SALIDA: C:\miguel\guardado-portal-por-nss.txt  (una linea por registro, separada por |; con ella
--   se arma un HTML para revisar que cada NSS exista en el biometrico).
--
-- Columnas: R|MODULO|FECHA|NSS|NOMBRE|PREDIO|CUENTA|ESTATUS|DETALLE|CAPTURO
--   ESTATUS: ACTIVO (EMP_STATUS 0 en BIO_EMPLEADO), BAJA (existe con otro estatus), CANDIDATO OCR
--   (no esta en el biometrico pero tiene solicitud de examen inicial) o NO EXISTE.
-- =============================================================================
SET LINESIZE 2000
SET PAGESIZE 0
SET HEADING OFF
SET FEEDBACK OFF
SET TRIMSPOOL ON
SET VERIFY OFF
SPOOL C:\miguel\guardado-portal-por-nss.txt

WITH g AS (
  SELECT 'CONSULTA' MODULO, FECHA F, TRIM(NSS) NSS,
         TIPO_CONSULTA || ' / ' || CAUSA || ' / ' || SUBSTR(MOTIVO_CONSULTA, 1, 60) DETALLE,
         NOMBRE_USUARIO CAPTURO
    FROM TBL_SERV_CONSULTA_MEDICA
  UNION ALL
  SELECT 'INCAPACIDAD', FECHA_REGISTRO, TRIM(NSS),
         'Folio ' || FOLIO_INCAPACIDAD || ' / ' || RAMO || ' / ' || RUBRO || ' / inicio ' || FECHA_INICIO
         || ' / ' || DIAS_AUTORIZADOS || ' dias',
         NOMBRE_USUARIO
    FROM TBL_SERV_INCAPACIDAD_MEDICA
  UNION ALL
  SELECT 'ACCIDENTE', FECHA_REGISTRO, TRIM(NSS),
         TIPO_RIESGO || ' / accidente ' || TO_CHAR(FECHA_ACCIDENTE, 'YYYY-MM-DD') || ' / ' || SUBSTR(DIAGNOSTICO, 1, 60),
         ID_USUARIO
    FROM SERV_MED_ACCIDENTE
  UNION ALL
  SELECT 'ANTIDOPING', FECHA_REGISTRO, TRIM(NSS),
         TIPO_PRUEBA || ' / ' || RESULTADO || ' / ' || SUSTANCIA, NULL
    FROM SERV_MED_ANTIDOPING_RESULTADO
  UNION ALL
  -- un renglon por persona y dia, con cuantas veces se guardo y el dictamen del ultimo guardado
  SELECT 'EXAMEN', MAX(FECHA_REGISTRO), TRIM(NSS),
         COUNT(*) || ' guardado(s) / dictamen final: ' || NVL(MAX(DICT) KEEP (DENSE_RANK LAST ORDER BY FECHA_REGISTRO, REG_ID), 'sin dictamen'),
         NULL
    FROM (SELECT h.*,
                 CASE WHEN TRIM(h.NO_APTO) IS NOT NULL AND UPPER(TRIM(h.NO_APTO)) NOT IN ('0','N','NO','FALSE') THEN 'NO APTO'
                      WHEN TRIM(h.APTO_RESTRINGIDO) IS NOT NULL AND UPPER(TRIM(h.APTO_RESTRINGIDO)) NOT IN ('0','N','NO','FALSE') THEN 'APTO RESTRINGIDO'
                      WHEN TRIM(h.APTO_CONDICIONADO) IS NOT NULL AND UPPER(TRIM(h.APTO_CONDICIONADO)) NOT IN ('0','N','NO','FALSE') THEN 'APTO CONDICIONADO'
                      WHEN TRIM(h.APTO) IS NOT NULL AND UPPER(TRIM(h.APTO)) NOT IN ('0','N','NO','FALSE') THEN 'APTO' END DICT
            FROM SERV_MED_RESULTADO_EXAMEN_HIST h)
   GROUP BY TRIM(NSS), TRUNC(FECHA_REGISTRO)
  UNION ALL
  SELECT 'EXAMEN CERRADO', FECHA_EXAMEN, TRIM(NSS),
         ORIGEN || ' / tipo ' || NVL(TIPO_EXAMEN, '-') || ' / ' || DICTAMEN, USUARIO
    FROM SERV_MED_EXAMEN_HISTORICO
  UNION ALL
  SELECT 'IMPRESO FIRMADO', IMPRESO_AT, TRIM(NSS), FORMATO || ' / ' || CODIGO, NULL
    FROM SERV_MED_FIRMA_IMPRESO
  UNION ALL
  -- solo lo subido en el portal: lo migrado del PHP tiene BUSINESS_KEY legacy-<id>
  SELECT 'ARCHIVO', CREATED_AT, TRIM(NSS),
         CASE WHEN FILE_TYPE IN ('examen_medico', 'laboratorio', 'nota_medica', 'nota_incapacidad')
              THEN FILE_TYPE ELSE 'adjunto de consulta' END
         || ' / ' || ORIGINAL_NAME || CASE WHEN STATUS <> 'ACTIVE' THEN ' / ' || STATUS END,
         NULL
    FROM SERV_MED_FS_FILE
   WHERE BUSINESS_KEY NOT LIKE 'legacy-%'
),
est AS (
  SELECT TRIM(EMP_NSS) NSS,
         MAX(CASE WHEN TO_CHAR(EMP_STATUS) = '0' THEN 1 ELSE 0 END) ACTIVO
    FROM BIO_EMPLEADO
   GROUP BY TRIM(EMP_NSS)
)
SELECT 'R|' || g.MODULO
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
 WHERE g.F >= DATE '2026-08-01'
 ORDER BY g.MODULO, g.F;

SPOOL OFF
SET PAGESIZE 50000
SET HEADING ON
SET FEEDBACK ON
