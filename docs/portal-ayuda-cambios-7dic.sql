-- =============================================================================
-- BASE: PORTAL (JDBC, dentro de BIOMETRICO), tabla SERV_MED_AYUDA_ARTICULO (ya existe).
-- Ayuda: cambios del 7-dic-2026.
--   1. carta-compromiso          (ACTUALIZA el articulo: ya no hay boton deshabilitado; condicion a cumplir;
--                                 sale en el impreso si se marca Si)
--   2. nota-exploracion-fisica   (nuevo) Post incapacidad: caja de 100 palabras
--   3. ishihara-periodico        (nuevo) Ishihara tambien en el periodico
--   4. cintura-cadera            (nuevo) Cintura y Cadera en Exploracion fisica
--   5. bandeja-filtro-cuenta     (nuevo) Bandeja EMNI: filtro por Cuenta
--
-- Mismo metodo que docs/portal-ayuda-formatos-tutoriales.sql: procedimiento temporal con MERGE por CLAVE
-- (si existe lo REEMPLAZA; si no, lo crea) y al final se borra.
-- OJO: si un administrador edito en el portal el articulo «carta-compromiso», su texto se reemplaza por este.
-- Abrir como UTF-8 (lleva acentos). Lo corre el usuario.
-- Despues: Administracion > Ayuda > Reindexar (si Meilisearch esta activo) o reiniciar el portal.
-- =============================================================================
SET DEFINE OFF;

CREATE OR REPLACE PROCEDURE PR_SERV_MED_AYUDA_UP(
    p_clave VARCHAR2, p_modulo VARCHAR2, p_titulo VARCHAR2, p_pregunta VARCHAR2,
    p_palabras VARCHAR2, p_cuerpo CLOB, p_enlace VARCHAR2, p_orden NUMBER) IS
BEGIN
  MERGE INTO SERV_MED_AYUDA_ARTICULO t USING (SELECT p_clave clave FROM dual) s ON (t.CLAVE = s.clave)
  WHEN MATCHED THEN UPDATE SET MODULO = p_modulo, TITULO = p_titulo, PREGUNTA = p_pregunta, PALABRAS_CLAVE = p_palabras,
       CUERPO = p_cuerpo, ENLACE = p_enlace, ORDEN = p_orden, UPDATED_AT = SYSTIMESTAMP, UPDATED_BY = 'SCRIPT'
  WHEN NOT MATCHED THEN INSERT (CLAVE, MODULO, TITULO, PREGUNTA, PALABRAS_CLAVE, CUERPO, ENLACE, ORDEN, CREATED_BY, UPDATED_BY)
       VALUES (p_clave, p_modulo, p_titulo, p_pregunta, p_palabras, p_cuerpo, p_enlace, p_orden, 'SCRIPT', 'SCRIPT');
END;
/

BEGIN
PR_SERV_MED_AYUDA_UP('carta-compromiso', 'EXAMEN_MEDICO', 'Carta compromiso (FT-SO-25)',
 '¿Cómo imprimo la carta compromiso? ¿Dónde escribo la condición a cumplir? ¿Por qué la carta sale con NA?',
 'carta compromiso, ft-so-25, condicion a cumplir, observaciones, na, imprimir carta, emni, examen inicial, requiere carta, si, no',
 'La carta compromiso se puede imprimir con **cualquier dictamen**, en todos los exámenes.

**Dónde se escribe la «Condición a cumplir»**
En **Resultado del examen**, debajo del Dictamen, en el cuadro **«Observaciones / Condición a cumplir (carta compromiso)»** (antes decía solo «Observaciones»). Lo que escribas ahí sale en la carta, en **CONDICIÓN A CUMPLIR**, y también en las Observaciones del impreso del examen.
Ejemplo: «Usar lentes durante la jornada». Si escribes **NA**, la carta sale con NA.

**Cómo sale la carta**
1. Marca **Carta compromiso: Sí** (en el EMNI, en **Pruebas adicionales**; en Examen médico, la casilla **Requiere carta compromiso** junto al dictamen). Las dos son el mismo dato.
2. **Guarda** el examen (en el EMNI, **Finalizar**).
3. Al imprimir el examen, la carta sale **junto con el impreso**, como una hoja más. También puedes imprimirla sola con el botón **Imprimir carta compromiso (FT-SO-25)**.

La carta se arma con lo **guardado**: lo que escribas sin guardar no aparece. Si te equivocaste, corrige el texto, guarda y vuelve a imprimir.

**Lo demás de la carta**: nombre, puesto, área, cuenta, agencia, tipo y fecha del examen salen solos. La firma del médico sale si la guardó en su perfil. **Fecha de cumplimiento** y las firmas del trabajador, jefe inmediato y Recursos Humanos se llenan a mano.', 'nss?tutorial=examen-formatos', 53);

PR_SERV_MED_AYUDA_UP('nota-exploracion-fisica', 'EXAMEN_MEDICO', 'Nota de exploración física (post incapacidad)',
 '¿Dónde anoto lo que veo en la revisión del trabajador en el examen post incapacidad?',
 'nota, exploracion fisica, post incapacidad, pos incapacidad, revision, ft-so-13, 100 palabras, plan terapeutico, atencion',
 'Solo en el examen **Post incapacidad (FT-SO-13)**: arriba de **Plan terapéutico** está la caja **Nota de exploración física**. Ahí se anota lo que se observa en la revisión del trabajador.

- Máximo **100 palabras**. Abajo de la caja se ve el contador («N de 100 palabras»); lo que pase del tope se corta.
- Se guarda con **Guardar examen**.
- Sale en el **impreso del FT-SO-13**. Si la dejas vacía, el impreso sale con las líneas en blanco para llenar a mano.', 'nss', 54);

PR_SERV_MED_AYUDA_UP('ishihara-periodico', 'EXAMEN_MEDICO', 'Prueba de Ishihara en el examen periódico',
 '¿En qué exámenes va la prueba de Ishihara? ¿Dónde la capturo en el periódico?',
 'ishihara, daltonismo, colores, vision, periodico, ft-so-17, pruebas adicionales, emni',
 'Servicio Médico definió que la prueba de **Ishihara** va en el **EMNI** y en el examen **Periódico**, en ningún otro.

- **Periódico:** en Examen médico, sección **Pruebas adicionales**, es la primera prueba (antes de FT-SO-08/10/01/14).
- **EMNI:** en la pantalla **Pruebas adicionales**, como siempre.

Es opcional: si se captura, sale en el impreso del examen; si no, no sale.', 'nss', 55);

PR_SERV_MED_AYUDA_UP('cintura-cadera', 'EXAMEN_MEDICO', 'Dónde se capturan Cintura y Cadera',
 '¿Dónde quedó la cintura y la cadera? Ya no las veo en Datos generales',
 'cintura, cadera, medidas, exploracion fisica, signos vitales, peso, talla, datos generales',
 'En **Examen médico**, **Cintura (cm)** y **Cadera (cm)** se movieron de «Datos generales» a **Exploración física**, junto a los signos vitales (Peso, Talla…), para encontrarlas donde se mide al trabajador.

- Se guardan con **Guardar examen** y salen en el impreso igual que antes.
- Los valores capturados antes del cambio se conservan.
- En el **EMNI** no cambió nada: siguen en la hoja de Exploración física.', 'nss', 56);

PR_SERV_MED_AYUDA_UP('bandeja-filtro-cuenta', 'EXAMEN_INICIAL_BANDEJA', 'Filtrar la bandeja de exámenes iniciales por Cuenta',
 '¿Cómo veo solo los exámenes iniciales de una cuenta?',
 'bandeja, examen inicial, emni, filtro, cuenta, filtrar, ocr, solicitudes',
 'En **Exámenes → Exámenes iniciales** (bandeja) hay un selector **Cuenta**.

- Elige una cuenta para ver solo sus solicitudes; **Todas** quita el filtro.
- La lista de cuentas sale de las solicitudes que hay en la bandeja.
- Se combina con los filtros de estatus y origen que ya existían.', 'examen-inicial/bandeja', 64);

COMMIT;
END;
/

DROP PROCEDURE PR_SERV_MED_AYUDA_UP;

-- Verificacion: articulos de este script
SELECT CLAVE, MODULO, TITULO, ENLACE, ACTIVO, UPDATED_AT
  FROM SERV_MED_AYUDA_ARTICULO
 WHERE CLAVE IN ('carta-compromiso', 'nota-exploracion-fisica', 'ishihara-periodico', 'cintura-cadera', 'bandeja-filtro-cuenta')
 ORDER BY ORDEN;
