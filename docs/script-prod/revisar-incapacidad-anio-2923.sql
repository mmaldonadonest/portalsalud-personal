-- =============================================================================
-- REVISAR LA INCAPACIDAD CON ANIO 2923 (31-oct-2026) -- SOLO LECTURA
--   En SERV_MED_V_INCAPACIDAD salio 1 incapacidad con inicio en el anio 2923 (fecha mal tecleada).
--   No cuenta en el Home (fuera del periodo), pero si se amplia el periodo aparece en el futuro.
--   Tambien lista las 3 de 2025 que parecen repetidas o vacias (REG_ID 1603, 1604, 1621, 1622).
--
-- BASE: BIOMETRICO de produccion (base del portal). Correr conectado como BIOMETRICO, con F5.
--   Lo corre el usuario. No modifica nada.
-- SALIDA: C:\miguel\revisar-incapacidad-2923.txt
-- =============================================================================
SET LINESIZE 400
SET PAGESIZE 50000
SET TRIMSPOOL ON
SET COLSEP '|'
SPOOL C:\miguel\revisar-incapacidad-2923.txt

PROMPT === Incapacidad con anio 2923
SELECT v.ID_ORIGEN REG_ID, TO_CHAR(v.FECHA, 'YYYY-MM-DD') INICIO_VISTA, i.FECHA_INICIO INICIO_TEXTO,
       i.FECHA_TERMINO TERMINO_TEXTO, i.DIAS_AUTORIZADOS DIAS, TRIM(i.NSS) NSS, SUBSTR(v.NOMBRE, 1, 35) NOMBRE,
       SUBSTR(v.CUENTA, 1, 25) CUENTA, i.FOLIO_INCAPACIDAD FOLIO, i.RAMO,
       TO_CHAR(i.FECHA_REGISTRO, 'YYYY-MM-DD HH24:MI') REGISTRADA
  FROM SERV_MED_V_INCAPACIDAD v
  JOIN TBL_SERV_INCAPACIDAD_MEDICA i ON v.FUENTE = 'PORTAL' AND TO_CHAR(i.REG_ID) = v.ID_ORIGEN
 WHERE v.FECHA >= DATE '2100-01-01';

PROMPT === 2025: repetidas o vacias
SELECT i.REG_ID, TRIM(i.NSS) NSS, i.FOLIO_INCAPACIDAD FOLIO, i.FECHA_INICIO INICIO, i.FECHA_TERMINO TERMINO,
       i.DIAS_AUTORIZADOS DIAS, i.RAMO, i.TIPO_INCAPACIDAD TIPO, i.RUBRO, i.URL_ARCHIVOS,
       TO_CHAR(i.FECHA_REGISTRO, 'YYYY-MM-DD HH24:MI:SS') REGISTRADA
  FROM TBL_SERV_INCAPACIDAD_MEDICA i
 WHERE i.REG_ID IN (1603, 1604, 1621, 1622)
 ORDER BY i.REG_ID;

SPOOL OFF
