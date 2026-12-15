-- BASE: SSO (SSO_PRODUCTIVA, la ADB). Conectado con el esquema que publica el ORDS «sso»
--       (el mismo donde vive TBL_APPS_USUARIO y el WS login/registro_app_v2).
-- 8-dic-2026. Cambia la contrasena de UN usuario para el Portal Salud (apps 13 y 27, las que valida registro_app_v2).
-- Correr como SCRIPT (F5) en SQL Developer o en SQL*Plus. Pide el NSS y la contrasena nueva al correr:
-- no trae ningun valor escrito a proposito.
-- NO hace COMMIT: al final revisa el conteo y decide COMMIT o ROLLBACK.
--
-- Ojo: TBL_APPS_USUARIO guarda la contrasena en texto plano y el login la compara sin mayusculas/minusculas
-- (upper(trim(password))). Por eso alguien pudo saber que dos personas tenian la misma.
-- Solo toca las filas de Portal Salud (13 y 27); si la persona entra a otras apps con otra fila, esas no cambian.

SET DEFINE ON
SET VERIFY OFF
SET SERVEROUTPUT ON

ACCEPT p_nss      CHAR PROMPT 'NSS del usuario (11 digitos): '
ACCEPT p_password CHAR PROMPT 'Contrasena nueva (minimo 8 caracteres): ' HIDE

PROMPT === 1) Respaldo de las filas actuales (C:\miguel\respaldosql) ===
-- Lleva la contrasena actual en claro para poder regresarla: borrar el archivo cuando ya no haga falta.
SPOOL C:\miguel\respaldosql\sso-tbl_apps_usuario-&&p_nss-antes.txt
SELECT emp_nss, id_app, password, SYSDATE AS respaldo
  FROM tbl_apps_usuario
 WHERE emp_nss = '&&p_nss'
 ORDER BY id_app;
SPOOL OFF

PROMPT === 2) Cambio (solo apps 13 y 27) ===
DECLARE
    v_nss  VARCHAR2(30)  := TRIM('&&p_nss');
    v_pwd  VARCHAR2(100) := '&&p_password';
    v_filas NUMBER;
BEGIN
    IF v_nss IS NULL OR NOT REGEXP_LIKE(v_nss, '^[0-9]{11}$') THEN
        RAISE_APPLICATION_ERROR(-20001, 'NSS invalido: deben ser 11 digitos. No se cambio nada.');
    END IF;
    IF v_pwd IS NULL OR LENGTH(TRIM(v_pwd)) < 8 THEN
        RAISE_APPLICATION_ERROR(-20002, 'Contrasena vacia o de menos de 8 caracteres. No se cambio nada.');
    END IF;
    IF UPPER(TRIM(v_pwd)) = UPPER(v_nss) THEN
        RAISE_APPLICATION_ERROR(-20003, 'La contrasena no puede ser el NSS. No se cambio nada.');
    END IF;

    UPDATE tbl_apps_usuario
       SET password = TRIM(v_pwd)
     WHERE emp_nss = v_nss
       AND id_app IN (13, 27);
    v_filas := SQL%ROWCOUNT;

    IF v_filas = 0 THEN
        RAISE_APPLICATION_ERROR(-20004, 'El NSS ' || v_nss || ' no tiene acceso a Portal Salud (13/27). No se cambio nada.');
    END IF;
    DBMS_OUTPUT.PUT_LINE('Filas cambiadas: ' || v_filas || ' (NSS ' || v_nss || '). Revisa y luego COMMIT o ROLLBACK.');
END;
/

PROMPT === 3) Verificacion: la contrasena nueva debe funcionar para Portal Salud ===
SELECT emp_nss, id_app,
       CASE WHEN UPPER(TRIM(password)) = UPPER(TRIM('&&p_password')) THEN 'NUEVA' ELSE 'otra' END AS contrasena
  FROM tbl_apps_usuario
 WHERE emp_nss = '&&p_nss'
 ORDER BY id_app;

PROMPT Si todo esta bien: COMMIT;   Si no: ROLLBACK;
UNDEFINE p_nss
UNDEFINE p_password
