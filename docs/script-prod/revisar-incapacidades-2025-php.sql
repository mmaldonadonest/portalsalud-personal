-- =============================================================================
-- REVISAR LAS INCAPACIDADES DE 2025 QUE CUENTA EL HOME (31-oct-2026) -- SOLO LECTURA
--   El Home cuenta 43 incapacidades; la mayoria son de ene-jun 2025. Este script las lista desde
--   la MISMA vista que lee el Home (SERV_MED_V_INCAPACIDAD, FECHA = inicio) para ver si son reales:
--   de donde vienen (PORTAL = TBL_SERV_INCAPACIDAD_MEDICA, que incluye lo del PHP; EXCEL = carga),
--   folio, NSS que existe, fechas y dias, y quien las capturo.
--   v2: FECHA_INICIO en la tabla es TEXTO (ORA-01861 en la v1); por eso se usa la vista.
--
-- BASE: BIOMETRICO de produccion (base del portal). Correr conectado como BIOMETRICO, con F5.
--   Lo corre el usuario. No modifica nada.
-- SALIDA: C:\miguel\revisar-incapacidades-2025.txt
-- =============================================================================
SET LINESIZE 400
SET PAGESIZE 50000
SET TRIMSPOOL ON
SET COLSEP '|'
SPOOL C:\miguel\revisar-incapacidades-2025.txt

ALTER SESSION SET NLS_DATE_FORMAT = 'YYYY-MM-DD';

PROMPT === Detalle (una fila por incapacidad que cuenta el Home en 2025)
SELECT v.FUENTE,
       v.ID_ORIGEN,
       v.FECHA                              INICIO,
       v.FECHA_TERMINO                      TERMINO,
       v.DIAS,
       TRIM(v.NSS)                          NSS,
       CASE WHEN v.NOMBRE IS NULL THEN 'NO EXISTE' ELSE 'existe' END EN_BIOMETRICO,
       SUBSTR(v.NOMBRE, 1, 35)              NOMBRE,
       SUBSTR(v.CUENTA, 1, 25)              CUENTA,
       v.FOLIO,
       v.RUBRO,
       v.RAMO,
       TO_CHAR(i.FECHA_REGISTRO, 'YYYY-MM-DD HH24:MI') REGISTRADA,
       SUBSTR(i.NOMBRE_USUARIO, 1, 25)      CAPTURO
  FROM SERV_MED_V_INCAPACIDAD v
  LEFT JOIN TBL_SERV_INCAPACIDAD_MEDICA i
         ON v.FUENTE = 'PORTAL' AND TO_CHAR(i.REG_ID) = v.ID_ORIGEN
 WHERE v.FECHA >= DATE '2025-01-01' AND v.FECHA < DATE '2026-01-01'
 ORDER BY v.FECHA, v.NSS;

PROMPT === Resumen por fuente y por quien capturo
SELECT v.FUENTE, SUBSTR(i.NOMBRE_USUARIO, 1, 30) CAPTURO, COUNT(*) INCAPACIDADES
  FROM SERV_MED_V_INCAPACIDAD v
  LEFT JOIN TBL_SERV_INCAPACIDAD_MEDICA i
         ON v.FUENTE = 'PORTAL' AND TO_CHAR(i.REG_ID) = v.ID_ORIGEN
 WHERE v.FECHA >= DATE '2025-01-01' AND v.FECHA < DATE '2026-01-01'
 GROUP BY v.FUENTE, SUBSTR(i.NOMBRE_USUARIO, 1, 30)
 ORDER BY 3 DESC;

PROMPT === Folios repetidos en 2025
SELECT v.FOLIO FOLIO_REPETIDO, COUNT(*) VECES
  FROM SERV_MED_V_INCAPACIDAD v
 WHERE v.FECHA >= DATE '2025-01-01' AND v.FECHA < DATE '2026-01-01'
   AND v.FOLIO IS NOT NULL
 GROUP BY v.FOLIO HAVING COUNT(*) > 1;

PROMPT === Total por anio que ve el Home (para cuadrar con el 43)
SELECT TO_CHAR(v.FECHA, 'YYYY') ANIO, v.FUENTE, COUNT(*) INCAPACIDADES
  FROM SERV_MED_V_INCAPACIDAD v
 WHERE v.FECHA >= DATE '2025-01-01'
 GROUP BY TO_CHAR(v.FECHA, 'YYYY'), v.FUENTE
 ORDER BY 1, 2;

SPOOL OFF
