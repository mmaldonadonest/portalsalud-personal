package com.onest.app.importer.nss;

import static com.onest.app.importer.nss.CampoNss.catalogo;
import static com.onest.app.importer.nss.CampoNss.decimal;
import static com.onest.app.importer.nss.CampoNss.decimalConSigno;
import static com.onest.app.importer.nss.CampoNss.entero;
import static com.onest.app.importer.nss.CampoNss.enteroNuevo;
import static com.onest.app.importer.nss.CampoNss.fecha;
import static com.onest.app.importer.nss.CampoNss.marca;
import static com.onest.app.importer.nss.CampoNss.nss;
import static com.onest.app.importer.nss.CampoNss.texto;
import static com.onest.app.importer.nss.CampoNss.textoObligatorio;

import java.util.List;

/**
 * Los 5 layouts con visto bueno del 10-oct-2026 (docs/09102026/) y los 4 del 12-oct
 * (docs/09102026/corregidos/: pos incapacidad, antidoping, medicamentos y material fijo). Los
 * encabezados son el contrato: si cambia una columna, se cambia aqui y en su DDL (excel-nss-01,
 * excel-nss-06 o excel-nss-07).
 *
 * <p>{@code empleado}: si las personas son empleados, nombre/genero/edad/cuenta/puesto se copian
 * del biometrico por NSS al cargar y el NSS tiene que existir alla. En examen de nuevo ingreso son
 * candidatos: esos datos vienen capturados en el propio layout.
 */
public enum LayoutNss {

    ATENCIONES("ATENCIONES", "SERV_MED_XLS_ATENCION", true, List.of(
            nss(),
            // 3-dic-2026: el nombre es obligatorio para una persona real (NSS en ceros = «sin persona» no lo trae;
            // se maneja con opcionalSiSinPersona en ValidadorNss). Se acepta como las 3 columnas (NOMBRE (S) +
            // apellidos) o como el nombre concatenado (columna NOMBRE, que es alias de NOMBRE (S)): el matching toma
            // el primer encabezado que exista, asi NOMBRE (S) gana y, si solo viene el concatenado, cae en NOMBRE.
            // Los apellidos pueden faltar (cuando solo llega el concatenado).
            textoObligatorio("NOMBRE (S)", "NOMBRE(S)|NOMBRES|NOMBRE", "NOMBRE", 160),
            CampoNss.textoQuePuedeFaltar("APELLIDO PATERNO", null, "APELLIDO_PATERNO", 160),
            CampoNss.textoQuePuedeFaltar("APELLIDO MATERNO", null, "APELLIDO_MATERNO", 160),
            // «N°» y «MUSCULO ESQUELETICAS»: asi titula esas columnas el formato 2026 de SM
            // (ACUMULADO MODIFICAR 2026, 12-nov-2026); se aceptan las dos formas
            catalogo("PREDIO", "N°|Nº", "PREDIO", "PREDIO", true),
            catalogo("AREA", "AREA", "AREA", true),
            fecha("FECHA", "FECHA", true),
            catalogo("RAMO", "RAMO", "RAMO_ATENCIONES", true),
            // «CAUSA DE CONSULTA»: asi viene en ATENCIONES 2026 ultimo.xlsx (12-nov-2026)
            catalogo("CAUSA", "CAUSA DE CONSULTA", "CAUSA", "CAUSA_CONSULTA", false),
            catalogo("CAUSAS MUSCULO ESQUELETICAS", "MUSCULO ESQUELETICAS", "LESION_ME", "LESION_ME", false),
            texto("DIAGNOSTICO", "DIAGNOSTICO", 1000),
            texto("TRATAMIENTO", "TRATAMIENTO", 1000),
            // 12-nov-2026 (decision del usuario): cuenta, edad y genero vienen en el Excel, son obligatorios y
            // GANAN sobre el biometrico (que muchas veces no los trae: EMP_FECHAN casi siempre vacia). Se leen
            // por nombre de encabezado, asi que el orden de las columnas no importa.
            textoObligatorio("CUENTA", "CUENTA", 160),
            // EDAD viene como RANGO (18 - 25 ... 55 +), igual que en nuevo ingreso: va a RANGO_EDAD
            // (excel-nss-18-atencion-rango-edad.sql). La columna EDAD queda para la del biometrico.
            catalogo("EDAD", "RANGO DE EDAD", "RANGO_EDAD", "RANGO_EDAD", true),
            catalogo("GENERO", "SEXO", "GENERO", "GENERO", true))),

    // 19-nov-2026: el formato 2026 de SM («2 EXAMEN NUEVO INGRESO 2026.xlsx», hoja EMNI) titula distinto cuatro
    // columnas (FECHA DE ATENCION, TIPO EXAMEN, PUESTO, EDAD): se aceptan las dos formas. El nombre viene dividido
    // (APELLIDO PATERNO, APELLIDO MATERNO, NOMBRE (S)) y ademas una columna NOMBRE con el nombre completo: esa NO se
    // carga (es la union de las otras tres; decision del usuario 19-nov), por eso NOMBRE (S) va primero. Un archivo
    // sin NOMBRE (S) (plantilla anterior) sigue tomando NOMBRE. Ya no trae ESTADO CIVIL ni ESCOLARIDAD (opcionales).
    EXAMEN_INGRESO("EXAMEN NUEVO INGRESO", "SERV_MED_XLS_EXAMEN_ING", false, List.of(
            nss(),
            texto("NOMBRE (S)", "NOMBRE(S)|NOMBRES|NOMBRE", "NOMBRE", 120),
            CampoNss.textoQuePuedeFaltar("APELLIDO_PATERNO", "APELLIDO PATERNO", "APELLIDO_PATERNO", 120),
            CampoNss.textoQuePuedeFaltar("APELLIDO_MATERNO", "APELLIDO MATERNO", "APELLIDO_MATERNO", 120),
            texto("PUESTO SOLICITADO", "PUESTO", "PUESTO_SOLICITADO", 160),
            catalogo("GENERO", "GENERO", "GENERO", false),
            // Rango y no edad (14-oct-2026): los Excel del servicio medico solo marcan el rango;
            // la edad exacta del candidato llega despues por OCR (fecha de nacimiento)
            catalogo("RANGO DE EDAD", "EDAD", "RANGO_EDAD", "RANGO_EDAD", false),
            texto("CUENTA", "CUENTA", 160),
            catalogo("PREDIO", "PREDIO", "PREDIO", true),
            catalogo("AREA", "AREA", "AREA", true),
            fecha("FECHA EXAMEN", "FECHA DE ATENCION", "FECHA", true),
            catalogo("TIPO DE EXAMEN", "TIPO EXAMEN", "TIPO_EXAMEN", "TIPO_EXAMEN_INGRESO", true),
            catalogo("STATUS", "DICTAMEN", "DICTAMEN", false),
            texto("DIAGNOSTICO", "DIAGNOSTICO", 1000),
            CampoNss.textoQuePuedeFaltar("ESTADO CIVIL", null, "ESTADO_CIVIL", 40),
            CampoNss.textoQuePuedeFaltar("ESCOLARIDAD", null, "ESCOLARIDAD", 60),
            // 19-nov-2026: SI = contratado, NO = no contratado (SM: 4,680 / 5,015 en 2026). Columna nueva:
            // docs/script-prod/excel-nss-19-status-contratacion.sql (base del portal) ANTES de cargar con este WAR
            CampoNss.catalogoQuePuedeFaltar("STATUS DE CONTRATACION", "STATUS_CONTRATACION", "SI_NO"),
            // 13-oct-2026: el Excel original las trae y el layout no (DDL excel-nss-12)
            texto("RESULTADOS PENDIENTES", "RESULTADOS_PENDIENTES", 500),
            texto("OBSERVACIONES", "OBSERVACIONES", 1000))),

    EXAMEN_PERIODICO("EXAMEN PERIODICO", "SERV_MED_XLS_EXAMEN_PER", true, List.of(
            nss(),
            catalogo("PREDIO", "PREDIO", "PREDIO", true),
            catalogo("AREA", "AREA", "AREA", true),
            // 24-nov-2026: SM pide «FECHA DE ATENCION» (asi viene el periodico 2026); «FECHA EXAMEN» de la
            // plantilla anterior se sigue aceptando
            fecha("FECHA DE ATENCION", "FECHA EXAMEN", "FECHA", true),
            catalogo("STATUS", "DICTAMEN", "DICTAMEN", false),
            texto("DIAGNOSTICO", "DIAGNOSTICO", 1000),
            texto("RESULTADOS PENDIENTES", "RESULTADOS_PENDIENTES", 500),
            texto("OBSERVACIONES", "OBSERVACIONES", 1000))),   // 13-oct-2026, DDL excel-nss-12

    // 30-nov-2026, formato de SM «5 INCAPACIDADES 2026»: IMSS e internas en la misma hoja con RUBRO; encabezados
    // largos («RAMO RT1 - RT2 - EG - MAT»), COSTOS en dos filas («COSTOS» sobre «ENF GRAL»...) y una columna de costo
    // INTERNA. No trae COSTO TOTAL (se suma, ValidadorNss), ALTA ni ST7: pueden faltar. Las columnas de dias por mes
    // no se leen: el portal ubica la incapacidad por su fecha de inicio.
    INCAPACIDADES("INCAPACIDADES", "SERV_MED_XLS_INCAPACIDAD", true, List.of(
            nss(),
            catalogo("PREDIO", "PREDIO", "PREDIO", true),
            catalogo("AREA", "AREA", "AREA", true),
            // Obligatorio en IMSS e internas (regla entre columnas en ValidadorNss: depende del RUBRO)
            texto("FOLIO", "FOLIO", 20),
            catalogo("RUBRO", "RUBRO", "RUBRO_INCAP", true),
            catalogo("RAMO", "RAMO RT1 - RT2 - EG - MAT", "RAMO", "RAMO_INCAPACIDADES", true),
            catalogo("TIPO", "TIPO DE INCAP (I - S - MAT)", "TIPO", "TIPO_INCAP", false),
            fecha("INICIO DE INCAPACIDAD", "FECHA", true),
            fecha("TERMINO DE INCAPACIDAD", "FECHA_TERMINO", false),
            CampoNss.enteroObligatorio("DIAS DE INCAPACIDAD", "DIAS DE INCAPACIDAD (DIAS SUBSIDIADOS)", "DIAS"),
            fecha("FECHA DE PRIMERA INCAPACIDAD", "FECHA_PRIMERA", false),
            decimal("SDI", "SDI"),
            decimal("PAGO (60%)", "PAGO_60"),
            CampoNss.decimal("COSTO ENF GRAL", "COSTOS ENF GRAL", "COSTO_ENF_GRAL"),
            CampoNss.decimal("COSTO MATERNIDAD", "COSTOS MATERNIDAD", "COSTO_MATERNIDAD"),
            CampoNss.decimal("COSTO LABORAL", "COSTOS LABORAL", "COSTO_LABORAL"),
            CampoNss.decimal("COSTO TRAYECTO", "COSTOS TRAYECTO", "COSTO_TRAYECTO"),
            // No tiene columna en la tabla (columnasNoGuardadas): solo entra a la suma del COSTO TOTAL
            CampoNss.decimalQuePuedeFaltar("COSTO INTERNA", "COSTOS INTERNA", "COSTO_INTERNA"),
            CampoNss.decimalQuePuedeFaltar("COSTO TOTAL", "COSTOS TOTAL", "COSTO_TOTAL"),
            texto("DIAGNOSTICO", "DIAGNOSTICO", 1000),
            texto("CAUSA", "CAUSA", 200),
            CampoNss.catalogoQuePuedeFaltar("ALTA INGRESO A LA OPERACION", "ALTA_OPERACION", "SI_NO"),
            CampoNss.catalogoQuePuedeFaltar("ST7", "ST7", "SI_NO"))),

    // 2-dic-2026: alias del formato de SM «6 ACCIDENTABILIDAD 2026» (hoja RIESGOS, encabezado en la fila 3).
    // Mismas columnas, otros nombres: INICIA = la FECHA del accidente, CONCLUYE = la fecha de alta (ST2),
    // PAGO (60%) = PAGO 60%, CAUSA DEL RIESGO = CAUSA DE RT, DIAGNOSTICO IMSS = DX IMSS.
    // 4-dic-2026 (usuario): se GUARDAN los datos de la persona (NOMBRE, CUENTA, PUESTO, EMPRESA, EDAD por rango)
    // para auditoria: un NSS en ceros SIN nombre se ve ficticio. Antes se ignoraban. APELLIDO PATERNO/MATERNO,
    // NOMBRE (S) y MES REPORTADO se siguen ignorando (el nombre completo ya viene en la columna NOMBRE).
    ACCIDENTES("ACCIDENTES", "SERV_MED_XLS_ACCIDENTE", true, List.of(
            nss(),
            catalogo("PREDIO", "PREDIO", "PREDIO", true),
            catalogo("AREA", "AREA", "AREA", true),
            // 4-dic-2026 (decision del usuario): INICIA (la FECHA del accidente) es OPCIONAL. El formato de SM trae
            // ~30 casos PENDIENTE / JURIDICO (BAJA INCONCLUSO) / IMPROCEDENTE que aun no tienen fecha de accidente;
            // antes tronaban el archivo completo (todo-o-nada). Ahora entran y quedan guardados para auditoria, pero
            // SIN fecha NO aparecen en el tablero de Accidentabilidad ni en el reporte anual (todo filtra por rango de
            // fechas); se ven solo en el expediente por NSS y en la exportacion hasta que tengan fecha. Requiere quitar
            // el NOT NULL de SERV_MED_XLS_ACCIDENTE.FECHA: docs/script-prod/excel-nss-24-accidente-fecha-opcional.sql
            // (CORRER ANTES del WAR, o el INSERT con fecha nula truena ORA-01400).
            fecha("FECHA", "INICIA", "FECHA", false),
            catalogo("TIPO DE RIESGO", "TIPO_RIESGO", "TIPO_RIESGO", true),
            texto("DX IMSS", "DIAGNOSTICO IMSS", "DX_IMSS", 1000),
            decimal("SDI", "SDI"),
            decimal("PAGO 60%", "PAGO (60%)", "PAGO_60"),
            // 2-dic-2026: el formato de SM no trae estas columnas; se marcan «puede faltar» para que el archivo
            // se reconozca igual (los Excel viejos que si las traian siguen funcionando) y quedan vacias.
            CampoNss.fechaQuePuedeFaltar("ST7 FECHA AVISO ACCIDENTE", "FECHA_AVISO_ST7"),
            fecha("ST2 FECHA ALTA ACCIDENTE", "CONCLUYE", "FECHA_ALTA_ST2", false),
            entero("DIAS", "DIAS"),
            // Puede venir negativo: el bloque IMPROCEDENTE de los Excel del servicio medico da
            // -3 dias x pago 60% cuando faltan las fechas. Decision 12-oct-2026: entra y se avisa.
            decimalConSigno("COSTO", "COSTO"),
            catalogo("STATUS DE CALIFICACION", "STATUS_CALIFICACION", "ESTATUS_ACCIDENTE", false),
            CampoNss.textoQuePuedeFaltar("DESCRIPCION BREVE DEL ACCIDENTE", null, "DESCRIPCION", 1000),
            catalogo("CAUSA DE RT", "CAUSA DEL RIESGO", "CAUSA_RT", "CAUSA_RT", false),
            // La columna en la tabla es STATUS (excel-nss-01: «STATUS DEL CASO»), no STATUS_CASO; el catalogo interno
            // si se llama STATUS_CASO. Mapear a STATUS_CASO tronaba el INSERT con ORA-00904 (bad SQL grammar).
            CampoNss.catalogoQuePuedeFaltar("STATUS", "STATUS", "STATUS_CASO"),
            CampoNss.fechaQuePuedeFaltar("FECHA PARA CALIFICACION", "FECHA_CALIFICACION"),
            CampoNss.textoQuePuedeFaltar("OBSERVACIONES", null, "OBSERVACIONES", 1000),
            // 4-dic-2026: datos de la persona para auditoria. NOMBRE/CUENTA/PUESTO ya tenian columna; RANGO_EDAD y
            // EMPRESA se agregan con docs/script-prod/excel-nss-23-accidente-persona.sql. «QuePuedeFaltar» para no
            // romper archivos de accidentes viejos que no traian estas columnas.
            CampoNss.textoQuePuedeFaltar("NOMBRE", null, "NOMBRE", 300),
            CampoNss.textoQuePuedeFaltar("CUENTA", null, "CUENTA", 160),
            CampoNss.textoQuePuedeFaltar("PUESTO", null, "PUESTO", 160),
            CampoNss.textoQuePuedeFaltar("EMPRESA", null, "EMPRESA", 160),
            CampoNss.catalogoQuePuedeFaltar("EDAD", "RANGO DE EDAD", "RANGO_EDAD", "RANGO_EDAD"))),

    // --- 12-oct-2026: layouts de docs/09102026/corregidos/ (DDL en excel-nss-06-ddl-pos-antidoping.sql)

    // Trae todas las columnas del periodico mas CAUSA: el reconocimiento por encabezados lo distingue
    // porque gana el layout con mas columnas presentes.
    // SIN FOLIO INCAPACIDAD (13-oct-2026, el usuario lo quito de la plantilla): los Excel historicos
    // no lo traen. La columna FOLIO_INCAPACIDAD de SERV_MED_XLS_EXAMEN_POS se queda (acepta nulo) y no
    // se llena. En el PORTAL si debe capturarse el folio (P12 del plan).
    EXAMEN_POS_INCAP("EXAMEN POS INCAPACIDAD", "SERV_MED_XLS_EXAMEN_POS", true, List.of(
            nss(),
            // 24-nov-2026: mismo sinonimo que el periodico. Si solo el periodico lo aceptara, un archivo de pos
            // incapacidad con «FECHA DE ATENCION» se reconoceria como PERIODICO (le sobra CAUSA) y no como el suyo
            fecha("FECHA DE ATENCION", "FECHA EXAMEN", "FECHA", true),
            catalogo("CAUSA", "CAUSA", "CAUSA_EXAMEN_POS_INCAP", false),
            catalogo("PREDIO", "PREDIO", "PREDIO", true),
            catalogo("AREA", "AREA", "AREA", true),
            catalogo("STATUS", "DICTAMEN", "DICTAMEN", false),
            texto("DIAGNOSTICO", "DIAGNOSTICO", 1000),
            texto("RESULTADOS PENDIENTES", "RESULTADOS_PENDIENTES", 500),
            texto("OBSERVACIONES", "OBSERVACIONES", 1000))),   // 13-oct-2026, DDL excel-nss-12

    // Solo empleados (decision 12-oct): el antidoping de candidatos se captura en el examen inicial
    ANTIDOPING("ANTIDOPING", "SERV_MED_XLS_ANTIDOPING", true, List.of(
            nss(),
            catalogo("PREDIO", "PREDIO", "PREDIO", true),
            catalogo("AREA", "AREA", "AREA", true),
            fecha("FECHA", "FECHA", true),
            catalogo("TIPO DE PRUEBA", "TIPO_PRUEBA", "TIPO_PRUEBA", true),
            catalogo("RESULTADO", "RESULTADO", "RESULTADO_PRUEBA", true),
            // 13-oct-2026: una columna por sustancia con 1 (en vez de una sola DOPING): una prueba
            // puede salir positiva a varias (hasta 6 en los Excel de 2025 y 2026). Se guardan juntas
            // en SUSTANCIA ("AMF, MET, THC"), ver ValidadorNss y columnasDerivadas().
            marca("AMF"), marca("BARB"), marca("BENZO"), marca("COC"), marca("LSD"), marca("MET"),
            marca("OPI"), marca("PVC"), marca("THC"), marca("SOLVENTE"), marca("OTRO"),
            decimal("ALCOHOLEMIA %", "ALCOHOLEMIA"),
            catalogo("CONCLUSION", "CONCLUSION", "CONCLUSION_ANTIDOPING", false),
            catalogo("STATUS", "STATUS", "STATUS_ANTIDOPING", false),
            texto("OBSERVACIONES", "OBSERVACIONES", 1000))),

    // 11-dic-2026: formatos de SM «ANTIDOPING 2026 NOV» y «ALCOHOLIMETRIA 2026 NOV-1» (encabezado en la fila 3). Un
    // archivo por tipo de prueba y SIN NSS: van a la MISMA tabla que el layout anterior (las graficas ya separan por
    // TIPO_PRUEBA) con NSS en ceros («sin persona»: cuentan en las graficas, no aparecen en ningun expediente) y
    // TIPO_PRUEBA fijo por layout (columnasDerivadas). empleado = false: sin NSS no hay biometrico que consultar; los
    // datos de la persona vienen en el archivo. FOLIO, RANGO_EDAD y EMPRESA: docs/script-prod/excel-nss-25-antidoping-
    // alcoholimetria-2026.sql (CORRER ANTES del WAR). El reemplazo por predio y mes va POR TIPO (XlsNssRepository):
    // subir el de alcoholimetria no borra el antidoping del mismo predio y mes. MES no se guarda (sale de la FECHA);
    // si no cuadra con la FECHA se avisa.
    // 14-dic-2026 (usuario): «es el mismo archivo» que alcoholimetria NOV 2026: si trae NSS se liga a la persona igual.
    // 14-dic-2026 (usuario): en pantalla solo «ANTIDOPING» (el de octubre quedo apagado); el enum no cambia porque
    // es lo que se guarda en SERV_MED_XLS_LOTE.LAYOUT
    ANTIDOPING_2026("ANTIDOPING", "SERV_MED_XLS_ANTIDOPING", true, List.of(
            CampoNss.nssQuePuedeFaltar(),
            catalogo("PREDIO", "PREDIO", "PREDIO", true),
            textoObligatorio("FOLIO", "FOLIO", 40),
            texto("MES", "MES_ARCHIVO", 20),
            fecha("FECHA", "FECHA", true),
            textoObligatorio("NOMBRE", "NOMBRE", 300),
            catalogo("EDAD", "RANGO DE EDAD", "RANGO_EDAD", "RANGO_EDAD", false),
            catalogo("GENERO", "SEXO", "GENERO", "GENERO", false),
            texto("EMPRESA", "AGENCIA", "EMPRESA", 160),
            texto("CUENTA", "CUENTA", 160),
            catalogo("AREA", "AREA", "AREA", true),
            texto("PUESTO", "PUESTO", 160),
            catalogo("RESULTADO", "RESULTADO", "RESULTADO_PRUEBA", true),
            // Hasta 4 sustancias: la primera bajo «SUBSTANCIA» y las otras en las 3 columnas SIN encabezado de junto
            // (celda combinada en el formato de SM). ValidadorNss.sustancias2026 las junta en SUSTANCIA.
            texto("SUBSTANCIA", "SUSTANCIA", "SUSTANCIA_ARCHIVO", 20),
            catalogo("CONCLUSION", "CONCLUSION", "CONCLUSION_ANTIDOPING", false),
            catalogo("STATUS", "STATUS", "STATUS_ANTIDOPING", false),
            // «ONSERVACIONES»: asi viene en el formato de SM (error de dedo). Trae el motivo de la prueba.
            texto("OBSERVACIONES", "ONSERVACIONES", "OBSERVACIONES", 1000))),

    // Mismas columnas que ANTIDOPING_2026, salvo: AGENCIA (= EMPRESA), «CANTIDAD %» en lugar de SUBSTANCIA y el motivo
    // en la columna SIN encabezado despues de STATUS (ValidadorNss.motivoAlcoholimetria2026).
    // 14-dic-2026 (formato «ALCOHOLIMETRIA NOV 2026», usuario): ahora trae NSS (ligado a la persona; si no esta en el
    // biometrico entra con aviso) y OBSERVACIONES con encabezado. Las dos pueden faltar (formato anterior).
    ALCOHOLIMETRIA_2026("ALCOHOLIMETRIA", "SERV_MED_XLS_ANTIDOPING", true, List.of(
            CampoNss.nssQuePuedeFaltar(),
            catalogo("PREDIO", "PREDIO", "PREDIO", true),
            textoObligatorio("FOLIO", "FOLIO", 40),
            texto("MES", "MES_ARCHIVO", 20),
            fecha("FECHA", "FECHA", true),
            textoObligatorio("NOMBRE", "NOMBRE", 300),
            catalogo("EDAD", "RANGO DE EDAD", "RANGO_EDAD", "RANGO_EDAD", false),
            catalogo("GENERO", "SEXO", "GENERO", "GENERO", false),
            texto("AGENCIA", "EMPRESA", "EMPRESA", 160),
            texto("CUENTA", "CUENTA", 160),
            catalogo("AREA", "AREA", "AREA", true),
            texto("PUESTO", "PUESTO", 160),
            catalogo("RESULTADO", "RESULTADO", "RESULTADO_PRUEBA", true),
            decimal("CANTIDAD %", "ALCOHOLEMIA %", "ALCOHOLEMIA"),
            catalogo("CONCLUSION", "CONCLUSION", "CONCLUSION_ANTIDOPING", false),
            catalogo("STATUS", "STATUS", "STATUS_ANTIDOPING", false),
            CampoNss.textoQuePuedeFaltar("OBSERVACIONES", null, "OBSERVACIONES", 1000))),

    // 27-nov-2026: layout de SM «8 MATERNIDAD 2026» (un renglon por caso, encabezado en dos filas que junta
    // CargaNssService.combinarEncabezados). FECHA ya no viene en el archivo: es el dia 1 del MES DETECCION
    // (lo arma ValidadorNss), y con esa FECHA se cuentan los casos en las graficas y se reemplaza por predio y
    // mes. El embarazo = NSS + FUM (o + FECHA PROBABLE DE PARTO si falta la FUM), en CLAVE_EMBARAZO. El folio
    // NO identifica el embarazo. DDL excel-nss-08, -16 y -20.
    // Antes (12-oct a 26-nov) FECHA era la fecha de corte y se llamo FECHA, FECHA DE CORTE o FECHA DE INGRESO;
    // en el formato de SM «FECHA DE INGRESO» es el ingreso a la empresa (2015-2026) y por eso cambio.
    MATERNIDAD("MATERNIDAD", "SERV_MED_XLS_MATERNIDAD", true, List.of(
            nss(),
            catalogo("PREDIO", "PREDIO", "PREDIO", true),
            catalogo("AREA", "AREA", "AREA", true),
            // ENE..DIC (abreviado o completo) sin anio: el anio sale del titulo o del nombre del archivo
            textoObligatorio("MES DETECCION", "MES_DETECCION", 20),
            fecha("FECHA DE INGRESO", "FECHA_INGRESO", false),
            // «SATAUS LABORAL»: asi viene en el formato de SM (error de dedo); se aceptan las dos
            catalogo("STATUS LABORAL", "SATAUS LABORAL", "STATUS_LABORAL", "ESTATUS_LABORAL", true),
            // EDAD (rango «26 - 35»), CUENTA y PUESTO del archivo van en columnas propias: la de las graficas
            // (EDAD, CUENTA, PUESTO) sigue siendo la del biometrico hasta que SM conteste cual se usa
            CampoNss.catalogoQuePuedeFaltar("EDAD", "RANGO DE EDAD", "RANGO_EDAD", "RANGO_EDAD"),
            CampoNss.textoQuePuedeFaltar("CUENTA", null, "CUENTA_ARCHIVO", 160),
            CampoNss.textoQuePuedeFaltar("PUESTO", null, "PUESTO_ARCHIVO", 160),
            fecha("FUM", "FUM", false),
            // 15-oct-2026: SEMANA y MES GESTACION de la plantilla anterior. El formato de SM trae «EDAD GESTACIONAL
            // SEMANAS / MESES» calculadas al dia en que se abre el archivo (106 semanas en un caso ya terminado):
            // no se leen
            enteroNuevo("SEMANA GESTACION", "SEMANA_GESTACION"),
            enteroNuevo("MES GESTACION", "MES_GESTACION"),
            // Los alias son los encabezados de dos filas ya juntados («PROBABLE» + «FECHA DE PARTO»)
            fecha("FECHA PROBABLE DE PARTO", "PROBABLE FECHA DE PARTO", "FECHA_PROB_PARTO", false),
            fecha("FECHA PROBABLE DE INCAP PRENATAL", "PROBABLE FECHA DE INCAP PRENATAL", "FECHA_PROB_INCAP_PRENATAL", false),
            fecha("FECHA PROBABLE REINICIO DE LABORES", "PROBABLE REINICIO DE LABORES", "FECHA_PROB_REINICIO", false),
            // SM usa una sola columna para el reinicio real y el inicio de la lactancia: llena las dos
            fecha("FECHA REAL DE REINICIO DE LABORES", "REINICIO DE LABORES (FECHA REAL) E INICIO DE LACTANCIA",
                    "FECHA_REAL_REINICIO", false),
            fecha("FECHA DE INICIO DE INCAPACIDAD", "INCAPACIDAD INICIO", "FECHA_INICIO_INCAP", false),
            // La plantilla trae "INCAOACIDAD" (error de dedo); se acepta tambien bien escrito
            fecha("FECHA DE TERMINO DE INCAOACIDAD", "FECHA DE TERMINO DE INCAPACIDAD|INCAPACIDAD TERMINO",
                    "FECHA_TERMINO_INCAP", false),
            texto("FOLIO DE INCAPACIDAD", "INCAPACIDAD FOLIO", "FOLIO_INCAPACIDAD", 20),
            fecha("FECHA INICIO DE LACTANCIA", "REINICIO DE LABORES (FECHA REAL) E INICIO DE LACTANCIA",
                    "FECHA_INICIO_LACTANCIA", false),
            fecha("FECHA TERMINO DE LACTANCIA", "LACTANCIA TERMINA", "FECHA_TERMINO_LACTANCIA", false),
            fecha("FECHA DE REANUDACION DE ACTIVIDADES EN HORARIO NORMAL",
                    "LACTANCIA REANUDA ACTIVIDADES EN HORARIO NORMAL", "FECHA_REANUDA_HORARIO", false),
            // El formato de SM ya no los trae
            CampoNss.fechaQuePuedeFaltar("CORREO DE AVISO EMBARAZO", "CORREO_AVISO_EMBARAZO"),
            CampoNss.fechaQuePuedeFaltar("CORREO DE AVISO LACTANCIA", "CORREO_AVISO_LACTANCIA"),
            CampoNss.fechaQuePuedeFaltar("CORREO DE AVISO TERMINO DE LACTANCIA", "CORREO_AVISO_TERM_LACT"))),

    // Consumibles: inventario del consultorio, sin NSS ni biometrico (empleado = false) y sin
    // contraparte en el portal. DDL en excel-nss-07-ddl-consumibles.sql.
    //
    // Medicamentos: un renglon por lote x predio x mes. La FECHA no se captura: se arma con MES y
    // AÑO (dia 1), ver ValidadorNss. "DIAS PARA CADUCAR" y "ORDEN FIFO" no se leen: son formulas
    // que cambian segun el dia en que se abre el archivo.
    MEDICAMENTOS("CONSUMIBLES MEDICAMENTOS", "SERV_MED_XLS_MEDICAMENTO", false, List.of(
            catalogo("PREDIO", "PREDIO", "PREDIO", true),
            catalogo("MES", "MES", "MES", true),
            entero("AÑO", "ANIO", true),
            catalogo("CATEGORIA", "CATEGORIA", "CATEGORIA_MEDICAMENTO", false),
            textoObligatorio("DESCRIPCION", "DESCRIPCION", 200),
            texto("LOTE", "LOTE_MEDICAMENTO", 60),
            fecha("FECHA DE INGRESO DEL LOTE", "FECHA_INGRESO", false),
            fecha("FECHA DE CADUCIDAD", "FECHA_CADUCIDAD", false),
            decimal("CANTIDAD MES ANTERIOR", "CANTIDAD_MES_ANT"),
            decimal("RECIBIDO EN EL MES", "RECIBIDO_MES"),
            decimal("CONSUMO SEMANA 1", "CONSUMO_S1"),
            decimal("CONSUMO SEMANA 2", "CONSUMO_S2"),
            decimal("CONSUMO SEMANA 3", "CONSUMO_S3"),
            decimal("CONSUMO SEMANA 4", "CONSUMO_S4"),
            decimal("CONSUMO SEMANA 5", "CONSUMO_S5"),
            decimal("TOTAL x LOTE", "TOTAL_LOTE"),
            decimal("CONSUMO ACUMULADO", "CONSUMO_ACUMULADO"),
            decimal("RESTANTE PARA USO x LOTE", "RESTANTE_LOTE"),
            decimal("TOTAL EN EXISTENCIA PARA PROXIMO MES", "EXISTENCIA_PROX_MES"))),

    // Material fijo: un renglon por recepcion de equipo. FECHA = FECHA DE RECEPCION.
    // TIPO DE MATERIAL sin catalogo por ahora (texto libre).
    MATERIAL_FIJO("CONSUMIBLES MATERIAL FIJO", "SERV_MED_XLS_MATERIAL_FIJO", false, List.of(
            catalogo("PREDIO", "PREDIO", "PREDIO", true),
            catalogo("EQUIPO", "EQUIPO", "EQUIPO", true),
            texto("TIPO DE MATERIAL", "TIPO_MATERIAL", 200),
            fecha("FECHA DE RECEPCION", "FECHA", true),
            catalogo("MOTIVO DE RECEPCION", "MOTIVO", "MOTIVO_RECEPCION", false),
            decimal("CANTIDAD SURTIDA", "CANTIDAD_SURTIDA"),
            fecha("FECHA DE BAJA", "FECHA_BAJA", false),
            decimal("CANTIDAD TOTAL SURTIDA", "CANTIDAD_TOTAL")));

    private final String hoja;
    private final String tabla;
    private final boolean empleado;
    private final List<CampoNss> campos;

    LayoutNss(String hoja, String tabla, boolean empleado, List<CampoNss> campos) {
        this.hoja = hoja;
        this.tabla = tabla;
        this.empleado = empleado;
        this.campos = campos;
    }

    /** Nombre de la pestana de captura en el layout. */
    public String hoja() {
        return hoja;
    }

    public String tabla() {
        return tabla;
    }

    public boolean empleado() {
        return empleado;
    }

    public List<CampoNss> campos() {
        return campos;
    }

    /**
     * Si acepta NSS 00000000000 = renglon "sin persona". Decision 30-oct-2026 para ATENCIONES (el 40%
     * viene asi y el servicio medico no tiene esos NSS); el 13-nov-2026 el usuario lo extendio a TODOS
     * los layouts con NSS: el evento ocurrio y debe contar. Cuenta en totales y graficas; no se cruza
     * con el biometrico ni aparece en el expediente de nadie, y se identifica despues por el propio NSS
     * en ceros. Un NSS real que no esta en el biometrico tambien entra, marcado EN_BIOMETRICO = 'N'
     * (regla del 3-nov-2026, CargaNssService.completarDelBiometrico). Consumibles no llevan NSS.
     */
    public boolean aceptaNssCeros() {
        // 11-dic-2026: los formatos de SM 2026 de antidoping/alcoholimetria no traen NSS; todo entra en ceros
        return (campos.stream().anyMatch(c -> c.tipo() == CampoNss.Tipo.NSS) && !exigeBiometrico()) || tipoPruebaFijo() != null;
    }

    /**
     * 30-nov-2026 (decision del usuario): una incapacidad es de un empleado dado de alta en el IMSS por Onest, asi
     * que su NSS TIENE que existir en el biometrico (activo o ya dado de baja: una baja posterior no borra la
     * incapacidad). Si no existe, o viene en ceros, el renglon se rechaza en vez de entrar marcado.
     * 2-dic-2026: lo mismo para ACCIDENTES (decision del usuario): un accidente de trabajo es de un empleado valido.
     */
    public boolean exigeBiometrico() {
        return this == INCAPACIDADES || this == ACCIDENTES;
    }

    /**
     * 4-dic-2026 (decision del usuario): layouts que se cargan completos o no se cargan. Si el archivo trae algun
     * renglon con error, no entra nada (para no tener que limpiar cargas parciales). Incapacidades, accidentes y
     * maternidad (esta ultima se sumo el 4-dic: cualquier fecha invalida, como el 1900 de una formula vacia, es error
     * y bloquea el archivo en vez de entrar «con ajuste»). Los demas siguen cargando los validos y dejando fuera los
     * que tienen error.
     */
    public boolean todoONada() {
        return this == INCAPACIDADES || this == ACCIDENTES || this == MATERNIDAD;
    }

    /** Columnas que se leen del Excel pero no existen en la tabla: solo sirven para calcular otra (ValidadorNss). */
    public List<String> columnasNoGuardadas() {
        return switch (this) {
            case INCAPACIDADES -> List.of("COSTO_INTERNA");
            // MES solo sirve para avisar si no cuadra con la FECHA; la primera sustancia se junta con las otras 3
            case ANTIDOPING_2026 -> List.of("MES_ARCHIVO", "SUSTANCIA_ARCHIVO");
            case ALCOHOLIMETRIA_2026 -> List.of("MES_ARCHIVO");
            default -> List.of();
        };
    }

    /**
     * 11-dic-2026 (usuario, opcion a): ANTIDOPING_2026 y ALCOHOLIMETRIA_2026 quedan APAGADOS hasta que SM termine el
     * layout: no salen en la lista de tipos ni se reconocen al subir el archivo, asi el WAR no depende del SQL
     * excel-nss-25. Para prenderlos, quitarlos de este switch (y correr antes excel-nss-25).
     * 14-dic-2026 (usuario): PRENDIDOS. excel-nss-25 ya corrido en produccion y el formato ya trae NSS. El interruptor
     * se queda para apagar un layout sin borrarlo: agregar aqui {@code case X -> false;}.
     * 14-dic-2026 (usuario): ANTIDOPING (plantilla de octubre) APAGADO: SM ya no la usa y en la lista se confundia
     * con el formato 2026. Lo ya cargado con ella sigue en la tabla y en las graficas (el lote guarda el nombre del enum).
     */
    public boolean activo() {
        return this != ANTIDOPING;
    }

    /** Layouts que se pueden cargar (los apagados no se ofrecen ni se detectan). */
    public static List<LayoutNss> activos() {
        return java.util.Arrays.stream(values()).filter(LayoutNss::activo).toList();
    }

    /** 11-dic-2026: tipo de prueba fijo de los formatos de SM 2026 (un archivo por tipo); null en los demas. */
    public String tipoPruebaFijo() {
        return switch (this) {
            case ANTIDOPING_2026 -> "ANTIDOPING";
            case ALCOHOLIMETRIA_2026 -> "ALCOHOLEMIA";
            default -> null;
        };
    }

    /**
     * Columnas que no vienen en el Excel pero se guardan, calculadas por ValidadorNss: la FECHA de
     * medicamentos (dia 1 de MES / AÑO, la necesitan el reemplazo por predio y mes y las graficas)
     * y la CLAVE_EMBARAZO de maternidad (agrupa el historial de cada embarazo).
     */
    public List<String> columnasDerivadas() {
        return switch (this) {
            case MEDICAMENTOS -> List.of("FECHA");
            case MATERNIDAD -> List.of("FECHA", "CLAVE_EMBARAZO");   // FECHA = dia 1 del MES DETECCION
            case ANTIDOPING -> List.of("SUSTANCIA");
            // 11-dic-2026: un tipo de prueba por archivo. 14-dic-2026: NSS y OBSERVACIONES ya son campos del layout
            // (pueden faltar; ValidadorNss.reglasPrueba2026 pone el NSS en ceros y el motivo de la columna sin titulo)
            case ANTIDOPING_2026 -> List.of("TIPO_PRUEBA", "SUSTANCIA");
            case ALCOHOLIMETRIA_2026 -> List.of("TIPO_PRUEBA");
            default -> List.of();
        };
    }
}
