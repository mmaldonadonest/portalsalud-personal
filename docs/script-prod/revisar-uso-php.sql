-- =============================================================================
-- QUE MODULOS USABA EL PHP, COMO CUADRA LA MIGRACION DE ARCHIVOS Y QUE VE EL DASHBOARD (30-oct-2026)
--
-- BASE: BIOMETRICO de produccion (base del portal). SOLO LECTURA. Lo corre el usuario, con F5.
-- SALIDA: C:\miguel\uso-php-salida.txt
--
-- Lo que el PHP dejo en la base:
--   * archivos (MySQL files -> SERV_MED_FS_FILE, BUSINESS_KEY legacy-<id>, con su fecha real DATE_UPLOAD)
--   * tags: pretest, checklist, firma, etc. (MySQL tags -> SERV_MED_TAG con SOURCE_ID; sin fecha real)
--   * consultas e incapacidades (TBL_SERV_*, el PHP y el portal escriben en las mismas)
--   * el examen vigente de cada NSS (SERV_MED_GENERALES, SERV_MED_RESULTADO_EXAMEN...: una fila por NSS, sin fecha)
-- Accidentes, antidoping, maternidad y restricciones NO existian en el PHP: son del portal.
-- =============================================================================
SET LINESIZE 200
SET PAGESIZE 50000
SET TRIMSPOOL ON
SPOOL C:\miguel\uso-php-salida.txt

PROMPT === A) Archivos del PHP por anio y tipo (fecha real de subida) ===
SELECT TO_CHAR(DATE_UPLOAD, 'YYYY') ANIO,
       SUM(CASE WHEN FILE_TYPE = 'examen_medico' THEN 1 ELSE 0 END) EXAMEN_MEDICO,
       SUM(CASE WHEN FILE_TYPE = 'laboratorio' THEN 1 ELSE 0 END) LABORATORIO,
       SUM(CASE WHEN FILE_TYPE = 'nota_incapacidad' THEN 1 ELSE 0 END) NOTA_INCAPACIDAD,
       SUM(CASE WHEN FILE_TYPE = 'nota_medica' THEN 1 ELSE 0 END) NOTA_MEDICA,
       SUM(CASE WHEN FILE_TYPE NOT IN ('examen_medico', 'laboratorio', 'nota_incapacidad', 'nota_medica')
                  OR FILE_TYPE IS NULL THEN 1 ELSE 0 END) ADJUNTO_CONSULTA,
       COUNT(*) TOTAL, COUNT(DISTINCT TRIM(NSS)) PERSONAS
  FROM SERV_MED_FS_FILE
 WHERE BUSINESS_KEY LIKE 'legacy-%'
 GROUP BY TO_CHAR(DATE_UPLOAD, 'YYYY')
 ORDER BY 1;

PROMPT === B) Corridas de la migracion de archivos (por dia en que se cargaron al portal) ===
-- La migracion grande fue el 1-oct (22,196). Si hay mas dias, hubo cargas posteriores del PHP.
SELECT TO_CHAR(CREATED_AT, 'YYYY-MM-DD') DIA_MIGRACION, COUNT(*) ARCHIVOS,
       TO_CHAR(MIN(DATE_UPLOAD), 'YYYY-MM-DD HH24:MI') PRIMERA_SUBIDA,
       TO_CHAR(MAX(DATE_UPLOAD), 'YYYY-MM-DD HH24:MI') ULTIMA_SUBIDA,
       MIN(TO_NUMBER(REGEXP_SUBSTR(BUSINESS_KEY, '[0-9]+$'))) ID_PHP_MIN,
       MAX(TO_NUMBER(REGEXP_SUBSTR(BUSINESS_KEY, '[0-9]+$'))) ID_PHP_MAX
  FROM SERV_MED_FS_FILE
 WHERE BUSINESS_KEY LIKE 'legacy-%'
 GROUP BY TO_CHAR(CREATED_AT, 'YYYY-MM-DD')
 ORDER BY 1;

PROMPT === B2) Total migrado y huecos en los id del PHP (ids que no llegaron) ===
SELECT COUNT(*) MIGRADOS,
       MIN(TO_NUMBER(REGEXP_SUBSTR(BUSINESS_KEY, '[0-9]+$'))) ID_MIN,
       MAX(TO_NUMBER(REGEXP_SUBSTR(BUSINESS_KEY, '[0-9]+$'))) ID_MAX,
       MAX(TO_NUMBER(REGEXP_SUBSTR(BUSINESS_KEY, '[0-9]+$')))
         - MIN(TO_NUMBER(REGEXP_SUBSTR(BUSINESS_KEY, '[0-9]+$'))) + 1 - COUNT(*) IDS_SIN_MIGRAR
  FROM SERV_MED_FS_FILE
 WHERE BUSINESS_KEY LIKE 'legacy-%';

PROMPT === C) Consultas e incapacidades por anio (PHP y portal escriben en las mismas tablas) ===
SELECT 'CONSULTAS' MODULO, TO_CHAR(FECHA, 'YYYY') ANIO, COUNT(*) REGISTROS, COUNT(DISTINCT TRIM(NSS)) PERSONAS,
       COUNT(DISTINCT NOMBRE_USUARIO) CAPTURISTAS
  FROM TBL_SERV_CONSULTA_MEDICA GROUP BY TO_CHAR(FECHA, 'YYYY')
UNION ALL
SELECT 'INCAPACIDADES', TO_CHAR(FECHA_REGISTRO, 'YYYY'), COUNT(*), COUNT(DISTINCT TRIM(NSS)), COUNT(DISTINCT NOMBRE_USUARIO)
  FROM TBL_SERV_INCAPACIDAD_MEDICA GROUP BY TO_CHAR(FECHA_REGISTRO, 'YYYY')
 ORDER BY 1, 2;

PROMPT === D) Tags del PHP por grupo (pretest, checklist, firma...; no traen fecha real) ===
SELECT NVL(TAG_GROUP, '(sin grupo)') GRUPO, COUNT(*) TAGS, COUNT(DISTINCT TRIM(NSS)) PERSONAS,
       COUNT(DISTINCT TYPE) CAMPOS
  FROM SERV_MED_TAG
 WHERE SOURCE_ID IS NOT NULL
 GROUP BY NVL(TAG_GROUP, '(sin grupo)')
 ORDER BY 2 DESC;

PROMPT === E) Examen capturado en el formulario (una fila por NSS, sin fecha) ===
SELECT 'SERV_MED_GENERALES' TABLA, COUNT(*) PERSONAS FROM SERV_MED_GENERALES
UNION ALL SELECT 'SERV_MED_RESULTADO_EXAMEN', COUNT(*) FROM SERV_MED_RESULTADO_EXAMEN
UNION ALL SELECT 'SERV_MED_RESULTADO_EXAMEN con dictamen', COUNT(*) FROM SERV_MED_RESULTADO_EXAMEN
           WHERE NVL(TRIM(APTO), '0') NOT IN ('0', 'N', 'NO')
              OR NVL(TRIM(NO_APTO), '0') NOT IN ('0', 'N', 'NO')
              OR NVL(TRIM(APTO_CONDICIONADO), '0') NOT IN ('0', 'N', 'NO')
              OR NVL(TRIM(APTO_RESTRINGIDO), '0') NOT IN ('0', 'N', 'NO');

PROMPT === F) Dashboard vs PHP por anio: lo que cuenta el Home contra la actividad del PHP ===
-- El Home cuenta las vistas SERV_MED_V_*; los PDF del PHP no entran a ninguna grafica.
SELECT a.ANIO,
       (SELECT COUNT(*) FROM SERV_MED_V_EXAMEN v WHERE TO_CHAR(v.FECHA, 'YYYY') = a.ANIO) HOME_EXAMENES,
       (SELECT COUNT(*) FROM SERV_MED_FS_FILE f WHERE f.BUSINESS_KEY LIKE 'legacy-%' AND f.FILE_TYPE = 'examen_medico'
           AND TO_CHAR(f.DATE_UPLOAD, 'YYYY') = a.ANIO) PDF_EXAMEN_PHP,
       (SELECT COUNT(*) FROM SERV_MED_V_INCAPACIDAD v WHERE TO_CHAR(v.FECHA, 'YYYY') = a.ANIO) HOME_INCAPACIDADES,
       (SELECT COUNT(*) FROM SERV_MED_FS_FILE f WHERE f.BUSINESS_KEY LIKE 'legacy-%' AND f.FILE_TYPE = 'nota_incapacidad'
           AND TO_CHAR(f.DATE_UPLOAD, 'YYYY') = a.ANIO) PDF_NOTA_INCAP_PHP,
       (SELECT COUNT(*) FROM SERV_MED_V_ATENCION v WHERE TO_CHAR(v.FECHA, 'YYYY') = a.ANIO) HOME_CONSULTAS
  FROM (SELECT DISTINCT TO_CHAR(DATE_UPLOAD, 'YYYY') ANIO FROM SERV_MED_FS_FILE WHERE BUSINESS_KEY LIKE 'legacy-%') a
 ORDER BY 1;

SPOOL OFF
