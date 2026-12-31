package com.onest.app.catalog.exameninicial.service;

import com.onest.app.catalog.examen.dto.ContactoEmergenciaDto;
import com.onest.app.catalog.examen.dto.DatosGeneralesExamenDto;
import com.onest.app.catalog.examen.dto.ExamItem;
import com.onest.app.catalog.examen.service.ContactoEmergenciaService;
import com.onest.app.catalog.examen.service.DatosGeneralesExamenService;
import com.onest.app.catalog.examen.repository.ExamenHistoricoRepository;
import com.onest.app.catalog.examen.service.AyudasFormato;
import com.onest.app.catalog.examen.service.ExamenService;
import com.onest.app.catalog.exameninicial.repository.ExamenBorradorRepository;
import com.onest.app.catalog.exameninicial.repository.ExamenBorradorRepository.Borrador;
import com.onest.app.catalog.exameninicial.repository.ExamenBorradorRepository.Finalizado;
import com.onest.app.catalog.nss.dto.EmpleadoDto;
import com.onest.app.catalog.nss.service.NssSearchService;
import com.onest.app.catalog.pretest.repository.MedTagRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * Examen medico inicial (FT-SO-04 rev. 05): captura por hojas, en el orden del formato, con
 * borrador que se guarda solo. Es una PANTALLA distinta sobre el MISMO almacen del modulo
 * Examen medico: al finalizar, los campos viajan al WS Servcio/Medico y a SERV_MED_TAG
 * exactamente igual que desde ese modulo (mismo catalogo de secciones, mismos servicios),
 * con el tipo de examen fijo en Admision. Asi el documento impreso, el dashboard y el
 * modulo general ven el mismo examen; lo unico propio de aqui es el borrador.
 *
 * <p>No redefine ni un campo: las secciones y sus claves salen de {@link ExamenService}
 * (CATALOGO); este servicio solo decide en que hoja va cada seccion.
 */
@Service
public class ExamenInicialService {

    private static final Logger log = LoggerFactory.getLogger(ExamenInicialService.class);

    /**
     * Hoja del asistente. {@code corto} es el nombre de la pestana (mismo ancho para las 10);
     * {@code tipo} dice si la plantilla agrega algo ademas de las secciones.
     */
    public record Hoja(int numero, String corto, String titulo, String ayuda, String tipo, List<String> secciones) {
    }

    /** {@code valores} = fieldName -> valor, para las plantillas que pintan campos sueltos por nombre. */
    public record SeccionVista(String nombre, List<ExamItem> items, Map<String, String> valores) {
    }

    /** {@code faltantes}: "Seccion › Campo" de lo que cuenta para el avance y esta vacio (9-nov: tooltip del avance). */
    // faltaCampos (12-nov-2026): el name de cada faltante, en el mismo orden, para que la pantalla lleve al campo
    public record HojaVista(Hoja hoja, List<SeccionVista> secciones, int capturados, int total, List<String> faltantes,
                            List<String> faltaCampos) {
    }

    /** Un empleo anterior (hasta 4, como el formato). Claves = CAMPOS_TRABAJO. */
    public record Trabajo(int indice, Map<String, String> campos) {
    }

    public record CampoTrabajo(String clave, String etiqueta) {
    }

    public record Vista(String nss, EmpleadoDto empleado, List<HojaVista> hojas, int hojaActual,
                        List<ContactoEmergenciaDto> contactos, List<Trabajo> trabajos,
                        DatosGeneralesExamenDto datosGenerales, String firmaGuardada,
                        Borrador borrador, Finalizado ultimoFinalizado, int avance, int capturados, int total,
                        boolean tablaBorrador, Candado candado, boolean candidatoOcr,
                        com.onest.app.integration.ocr.SolicitudExamen solicitud, boolean atendidoPorOtro,
                        String agencia, String agenciaElegida, String telefonoSalud,
                        Map<String, String> oknoElegidos, Map<String, String> certificacion,
                        String motivoExamen) {

        /** Motivos del consentimiento FT-SO-11 (codigo -> texto), para los botones de la ficha. */
        public Map<String, String> motivosExamen() {
            return com.onest.app.catalog.examen.service.ExamenDocumentoService.MOTIVOS_CONSENTIMIENTO;
        }

        /** Los 10 tipos de trabajo del FT-SO-31, en su orden (para la plantilla). */
        public List<String> trabajosCertificacion() {
            return com.onest.app.catalog.examen.service.CertificacionAptitudService.TRABAJOS;
        }

        /** Predeterminado del FT-SO-04 para el selector de agencia. */
        public String agenciaPredeterminada() {
            return com.onest.app.catalog.examen.service.ExamenDocumentoService.AGENCIA_PREDETERMINADA;
        }

        /** Reglas de captura del FT-SO-04 rev. 05 por fieldName (para la plantilla). */
        public Map<String, AyudasFormato.Ayuda> ayudas() {
            return AyudasFormato.AYUDAS_EMNI;
        }

        /**
         * Textos anteriores al 25-nov-2026 («SIN AGREGADOS», «AUSENTES»...): un examen capturado con ellos sigue
         * abriendo con Sí (la plantilla los acepta como normales).
         */
        public Map<String, AyudasFormato.Ayuda> ayudasAnteriores() {
            return AyudasFormato.AYUDAS;
        }

        /** true si algun campo de la seccion tiene ayuda del formato (se pinta con OK/NO). */
        public boolean conAyuda(SeccionVista s) {
            return AyudasFormato.alguno(s.items());
        }

    }


    /**
     * Hoja 5 (patologicos): el FT-SO-04 trae la "X" impresa en NO en las sub-listas
     * (oftalmologico, cardio, digestivo, ...). Al abrir, lo que no tenga valor aparece en No.
     * Quedan fuera las preguntas que el formato deja sin marcar (cargas, perforaciones,
     * tatuajes, alergias).
     */
    private static final int HOJA_PATOLOGICOS = 5;
    /**
     * 25-nov-2026 (Word SM «errores11252026», puntos 8-10): estas 4 preguntas de APP toxicologico se ven en su
     * propio bloque «APP: otro» (banda azul marino con «Todo normal»); siguen en SERV_MED_TOXI_NO_PATO. Antes
     * abrian sin marcar; ahora abren en No con «NEGADO», como todo el resto de la hoja.
     */
    private static final Set<String> APP_OTRO = Set.of(
            "SERV_MED_TOXI_NO_PATO.ALT_CARGA ", "SERV_MED_TOXI_NO_PATO.PERFORACIONES",
            "SERV_MED_TOXI_NO_PATO.TATUAJES", "SERV_MED_TOXI_NO_PATO.ALERGIAS");
    private static final String SECCION_TOXICOLOGICO = "APP: toxicológico";
    public static final String SECCION_APP_OTRO = "APP: otro";
    /** Hoja 5: observacion del No (SM, 25-nov). Heredofamiliares conserva «NEGADOS» del FT-SO-04. */
    private static final String NEGADO = "NEGADO";
    /**
     * Etiquetas de No patologicos (25-nov-2026, Word SM puntos 4-6). Antes era un mapa literal en la plantilla y en
     * las capturas de SM no se aplicaba (salia «Baño», «Frecuencia (hobbies)»); en Java no depende del parser.
     */
    // 26-nov-2026 (usuario): etiquetas sin parentesis para que se vean unificadas (solo pantalla; el impreso no cambia)
    public static final Map<String, String> ETIQUETAS_APNP = Map.of(
            "BAÑO", "Baño a la semana",
            "CAMBIO_DE_ROPA", "Cambio de ropa a la semana",
            // 26-nov-2026 (SM): Si/No (hay quien no acostumbra el aseo bucal) + frecuencia en texto aparte
            "ASEO_BUCAL", "Aseo bucal",
            "ASEO_BUCAL_FREC", "Frecuencia aseo bucal",
            // 27-nov-2026 (usuario, captura de SM): «Frecuencia semanal» en las dos; ya van junto a su Deporte u Hobbies
            "FC1", "Frecuencia semanal",
            // 26-nov-2026 (usuario): igual que Deporte -> Hobbies en texto («NINGUNO», «LEER») y frecuencia numerica
            "HOBBIES_PASATIEMPOS", "Hobbies / pasatiempos",
            "FC2", "Frecuencia semanal");

    /** Nombre en pantalla distinto al del catalogo (punto 11: «cardiovascular» -> «cardiopatías»). */
    // 26-nov-2026: la banda de Ishihara se llama «Pruebas adicionales» (Ishihara + FT-SO-08/10/01/14)
    private static final Map<String, String> NOMBRE_EN_PANTALLA = Map.of("APP: cardiovascular", "APP: cardiopatías",
            com.onest.app.catalog.examen.service.Ishihara.SECCION, "Pruebas adicionales");

    /**
     * Hoja 3 (heredofamiliares, 15-oct-2026): el FT-SO-04 trae "NEGADOS" como observacion
     * predeterminada. Al abrir, lo vacio aparece en No con "NEGADOS" (Obesidad y Otras solo No:
     * el formato no les pone texto). El medico solo marca Si donde hay antecedente.
     */
    private static final int HOJA_HEREDOFAMILIARES = 3;
    /** 25-nov-2026 (Word SM, punto 2): Obesidad y Otras tambien llevan «NEGADOS»; ya no hay excepciones. */
    private static final Set<String> SIN_NEGADOS = Set.of();
    private static final String NEGADOS = "NEGADOS";
    /** E-030 (10-nov): no cuentan para el avance (FUP puede ir en blanco; genitales cuenta como uno). */
    private static final String CAMPO_FUP = "SERV_MED_ANT_GIN_OBSTETRICOS.FUP";
    private static final List<String> GENITALES = List.of("SERV_MED_GENITALES.MASCULINO", "SERV_MED_GENITALES.FEMENINO");
    /**
     * 17-nov-2026 (decision del usuario): la fecha de una vacuna solo falta si la vacuna esta en Si. Con No o sin
     * contestar no se pide (antes salian en «Falta capturar» aunque no se hubiera aplicado). Fecha -> su Si/No.
     */
    private static final Map<String, String> FECHA_SI_VACUNA = Map.of(
            "TAG.fechaINFLUEN", "SERV_MED_INMUNIZACIONES.INFLUENZA",
            "TAG.fechaTD", "SERV_MED_INMUNIZACIONES.TD");

    /** Clave del borrador con la agencia elegida (solo existe si la base no trae agencia). */
    private static final String CAMPO_AGENCIA = "agenciaExamen";
    /** Motivo del examen para el consentimiento FT-SO-11 (27-nov-2026), en la ficha; tag EXM_MOTIVO_EXAMEN. */
    private static final String CAMPO_MOTIVO = "motivoExamen";
    /** 30-dic-2026: la pantalla manda "1" si al finalizar quedaron campos sin capturar (solo cuenta con No apto). */
    private static final String CAMPO_INCOMPLETO = "exIniIncompleto";
    /** Marca del No apto que omitio secciones: con "1" el FT-SO-04 se imprime en una hoja (ficha + dictamen). */
    public static final String TAG_NOAPTO_CORTO = "EXM_NOAPTO_CORTO";

    /** Clave del borrador con el telefono actualizado del trabajador (solo Portal Salud). */
    private static final String CAMPO_TELEFONO = "telefonoSalud";

    /** Sí/No elegido en exploracion: solo vive en el borrador, lo que se guarda es el texto. */
    private static final String PREFIJO_OKNO = "OKNO.";

    /**
     * FT-SO-31 desde «Plan terapéutico» (13-nov-2026, pedido del usuario, solo EMNI): «¿Desea emitir dictamen
     * de certificación de aptitud médica laboral?» Sí / N/A. Con Sí se capturan aqui los 10 tipos de trabajo;
     * viven en el borrador con este prefijo (no van al WS) y al finalizar se expide el dictamen.
     * Claves: EMITIR (SI | NA), APTITUD_i, ESPECIFICAR_i, CENTRO.
     */
    public static final String PREFIJO_FTSO31 = "FTSO31EMNI.";
    private static final String CAMPO_EMITIR = PREFIJO_FTSO31 + "EMITIR";

    /**
     * Candado: el inicial es de nuevo ingreso. Si la persona ya tiene un examen capturado desde
     * el modulo general (o del PHP) y nunca uno inicial, finalizar aqui pisaria un examen
     * vigente: se bloquea. Un inicial previo (p.ej. no apto que se vuelve a examinar) NO
     * bloquea. {@code motivo} vacio = sin candado.
     */
    public record Candado(boolean bloqueado, String motivo) {
        static final Candado ABIERTO = new Candado(false, "");
    }

    /**
     * Evento: un examen inicial quedo finalizado (ya en el WS y en el historico). Lo escucha la
     * integracion OCR para cerrar la solicitud y avisar; va por evento para no crear un ciclo
     * (SolicitudExamenService usa candado() de este servicio).
     */
    public record ExamenInicialFinalizado(String nss, String dictamen) {
    }

    /** Orden y agrupacion del FT-SO-04 rev. 05 (hoja 1 de 3 .. 3 de 3 del Excel, partidas en 10 pasos). */
    public static final List<Hoja> HOJAS = List.of(
            new Hoja(1, "Ficha", "Ficha de identificación", "Datos del trabajador (vienen del biométrico) y teléfonos de emergencia.", "FICHA", List.of()),
            new Hoja(2, "Laborales", "Antecedentes laborales", "Edad al iniciar, cuántos trabajos, pensión y hasta 4 empleos anteriores.", "LABORAL",
                    List.of("Antecedentes laborales (resumen)")),
            new Hoja(3, "Heredofamiliares", "Antecedentes heredofamiliares", "Lo normal es No (en verde): «Todo normal» pone No y «NEGADOS» en observaciones. Marca Sí donde haya antecedente y escríbelo.", "SECCIONES",
                    List.of("Neurología", "Cardiopatía", "Neumopatía", "Toxicológico", "Nefropatías", "Endocrinas", "Obesidad", "Mentales", "Generales", "Otras")),
            new Hoja(4, "No patológicos", "No patológicos, inmunizaciones y gineco-obstétricos", "", "SECCIONES",
                    List.of("APNP (no patológicos)", "Inmunizaciones", "Gineco-obstétricos (AGO)")),
            new Hoja(5, "Patológicos", "Antecedentes personales patológicos", "Todo abre en No con «NEGADO»: marca Sí solo donde haya antecedente y escríbelo.", "SECCIONES",
                    List.of("APP: personales patológicos", "APP: oftalmológico", "APP: digestivo", "APP: renal", "APP: sistema nervioso",
                            "APP: músculo-esquelético", "APP: cardiovascular", "APP: toxicológico", "APP: endocrino")),
            new Hoja(6, "Padecimiento", "Padecimiento actual e interrogatorio", "", "SECCIONES",
                    List.of("Padecimiento actual", "Interrogatorio por aparatos")),
            new Hoja(7, "Exploración", "Exploración física", "Signos vitales, cabeza y cuello. Sí pone el texto del formato («SIN AGREGADOS», «AUSENTES»...); con No escribe el hallazgo.", "EXPLORACION",
                    // C-069 (10-nov): Ishihara junto a Agudeza visual (opcional)
                    List.of("Exploración física", "Cráneo", "Agudeza visual",
                            com.onest.app.catalog.examen.service.Ishihara.SECCION, "Oídos", "Cuello", "Nariz", "Tórax")),
            new Hoja(8, "Columna y piel", "Columna, abdomen, extremidades, piel y osteomuscular", "Sí pone el texto del formato; con No escribe el hallazgo. «Todo normal» pone Sí en todo el bloque; «Todo normal en la hoja» lo hace en todos y pone 0 en lo vacío del osteomuscular (FT-SO-05), que va al final.", "SECCIONES",
                    // FT-SO-05 (9-nov-2026): el cuestionario osteomuscular va en todos los examenes; aqui, junto a columna y extremidades
                    List.of("Columna vertebral", "Columna (movilidad)", "Abdomen", "Genitales", "Urinario", "Extremidades", "Piel",
                            com.onest.app.catalog.examen.service.Osteomuscular.SECCION)),
            new Hoja(9, "Boca y dientes", "Boca y dientes", "Dientes en notación FDI (11-48). Solo anota los que tengan hallazgo.", "SECCIONES",
                    List.of("Boca", "Dientes")),
            new Hoja(10, "Cierre", "Estudios, diagnóstico, plan y resultado", "Diagnóstico del catálogo ICD, dictamen y firma del trabajador.", "CIERRE",
                    List.of("Estudios realizados", "Diagnóstico", "Plan terapéutico", "Resultado del examen")));

    public static final List<CampoTrabajo> CAMPOS_TRABAJO = List.of(
            new CampoTrabajo("empresa", "Nombre de la empresa"), new CampoTrabajo("giro", "Giro industrial"),
            new CampoTrabajo("puesto", "Puesto"), new CampoTrabajo("turno", "Turno"),
            new CampoTrabajo("antiguedad", "Antigüedad"), new CampoTrabajo("salida", "Salida (año)"),
            new CampoTrabajo("descripcion", "Descripción de puesto"), new CampoTrabajo("riesgos", "Riesgos"),
            new CampoTrabajo("epp", "EPP utilizado"), new CampoTrabajo("observaciones", "Obs."));

    private static final int MAX_TRABAJOS = 4;
    private static final String TIPO_ADMISION = "1";

    private final ExamenService examenService;
    private final ContactoEmergenciaService contactoEmergenciaService;
    private final DatosGeneralesExamenService datosGeneralesExamenService;
    private final NssSearchService nssSearchService;
    private final MedTagRepository tags;
    private final ExamenBorradorRepository borradores;
    private final ExamenHistoricoRepository historico;
    private final com.onest.app.integration.ocr.SolicitudExamenRepository solicitudes;
    private final ApplicationEventPublisher eventos;
    private final com.onest.app.integration.ocr.SolicitudExamenService solicitudService;
    private final com.onest.app.catalog.examen.service.ExamenDocumentoService documentoService;
    private final com.onest.app.catalog.examen.service.CertificacionAptitudService certificacion;

    public ExamenInicialService(ExamenService examenService, ContactoEmergenciaService contactoEmergenciaService,
                                DatosGeneralesExamenService datosGeneralesExamenService, NssSearchService nssSearchService,
                                MedTagRepository tags, ExamenBorradorRepository borradores, ExamenHistoricoRepository historico,
                                com.onest.app.integration.ocr.SolicitudExamenRepository solicitudes, ApplicationEventPublisher eventos,
                                @org.springframework.context.annotation.Lazy com.onest.app.integration.ocr.SolicitudExamenService solicitudService,
                                com.onest.app.catalog.examen.service.ExamenDocumentoService documentoService,
                                com.onest.app.catalog.examen.service.CertificacionAptitudService certificacion) {
        this.documentoService = documentoService;
        this.certificacion = certificacion;
        this.examenService = examenService;
        this.contactoEmergenciaService = contactoEmergenciaService;
        this.datosGeneralesExamenService = datosGeneralesExamenService;
        this.nssSearchService = nssSearchService;
        this.tags = tags;
        this.borradores = borradores;
        this.historico = historico;
        this.solicitudes = solicitudes;
        this.eventos = eventos;
        this.solicitudService = solicitudService;
    }

    /** Dictamen vigente en el WS como codigo del contrato OCR (APTO, NO_APTO...), o vacio. */
    public String dictamenVigenteCodigo(String nss) {
        return examenService.dictamenVigente(nss);
    }

    /** Fecha del ultimo examen conocido (historico) en yyyy-MM-dd, o null si solo esta en el WS sin fecha util. */
    public String fechaExamenVigente(String nss) {
        try {
            return historico.ultimo(nss).map(r -> r.fechaExamen().toLocalDate().toString()).orElse(null);
        } catch (org.springframework.dao.DataAccessException ex) {
            return null;
        }
    }

    /**
     * Regla del candado (3-oct-2026): permitido si ya hubo un inicial (historico o constancia
     * del borrador); bloqueado si no lo hubo y la persona ya tiene examen con dictamen, sea
     * por el historico (origen GENERAL) o por el WS (capturado antes de existir el historico).
     */
    /**
     * Regla del candado (afinada 5-oct-2026). Se PERMITE finalizar un inicial cuando:
     * (a) el ultimo examen de la persona fue un inicial NO APTO (se vuelve a examinar), o
     * (b) la persona no es empleado: candidato con solicitud de OCR, o sin registro en el biometrico.
     * Se BLOQUEA cuando ya es empleado y tiene cualquier examen (inicial apto, periodico, o dictamen
     * en el WS): finalizar aqui pisaria su examen vigente; eso se captura en Examen medico.
     * {@code esEmpleado} = null -> se consulta el biometrico.
     */
    public Candado candado(String nss, boolean huboInicialSegunBorrador) {
        return candado(nss, huboInicialSegunBorrador, null);
    }

    public Candado candado(String nss, boolean huboInicialSegunBorrador, Boolean esEmpleado) {
        ExamenHistoricoRepository.Registro ultimo = null;
        try {
            ultimo = historico.ultimo(nss).orElse(null);
        } catch (org.springframework.dao.DataAccessException ex) {
            log.warn("[examen-inicial] SERV_MED_EXAMEN_HISTORICO no disponible: {}", ex.getMostSpecificCause().getMessage());
        }
        // (a) re-examen tras un inicial no apto
        if (ultimo != null && ExamenHistoricoRepository.ORIGEN_INICIAL.equals(ultimo.origen()) && "no_apto".equals(ultimo.dictamen())) {
            return Candado.ABIERTO;
        }
        // (b) no es empleado todavia: candidato OCR o sin registro en biometrico
        boolean empleado = esEmpleado != null ? esEmpleado : esEmpleadoEnBiometrico(nss);
        if (!empleado) {
            return Candado.ABIERTO;
        }
        java.time.format.DateTimeFormatter f = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy");
        if (ultimo != null) {
            String origen = ExamenHistoricoRepository.ORIGEN_INICIAL.equals(ultimo.origen()) ? "examen inicial" : "examen médico";
            return new Candado(true, "Este trabajador ya es empleado y tiene un " + origen + " finalizado el "
                    + ultimo.fechaExamen().format(f) + " (" + etiquetaDictamen(ultimo.dictamen())
                    + "). El examen inicial es solo de nuevo ingreso; sus siguientes exámenes van en Examen médico.");
        }
        String dictamenWs = examenService.dictamenVigente(nss);
        if (!dictamenWs.isBlank()) {
            return new Candado(true, "Este trabajador ya es empleado y tiene un examen médico vigente con dictamen "
                    + etiquetaDictamen(dictamenWs) + ". El examen inicial es solo de nuevo ingreso; captura en Examen médico.");
        }
        return Candado.ABIERTO;
    }

    /**
     * C-068 (10-nov-2026, Word de SM punto 4: "quitar bloqueo y candado... hay actualizaciones periodicas"):
     * en la pantalla del examen inicial el candado ya NO bloquea; se convierte en aviso (bloqueado=false,
     * motivo = texto del aviso). La regla {@link #candado} sigue igual para la integracion OCR, que la usa
     * para no crear solicitudes de nuevo ingreso a quien ya es empleado.
     */
    static Candado avisoActualizacion(Candado c) {
        if (c == null || !c.bloqueado()) {
            return Candado.ABIERTO;
        }
        String m = c.motivo();
        int corte = m.indexOf(" El examen inicial es solo de nuevo ingreso");
        return new Candado(false, (corte > 0 ? m.substring(0, corte) : m)
                + " Puedes actualizarlo aquí: al finalizar se registra como un nuevo examen inicial.");
    }

    /** true si el biometrico lo tiene como empleado con registro (no candidato OCR ni "Sin Registro de Usuario"). */
    private boolean esEmpleadoEnBiometrico(String nss) {
        try {
            return nssSearchService.findByNss(nss)
                    .map(r -> "EMPLEADO".equals(r.tipo()) && !r.candidatoOcr())
                    .orElse(false);
        } catch (RuntimeException ex) {
            log.warn("[examen-inicial] no se pudo consultar el biometrico para {}: {}", nss, ex.getMessage());
            return true; // ante la duda, se bloquea: es la opcion que no pisa datos
        }
    }

    /** Nombre del bloque como se ve en pantalla (lista «Falta capturar»): «APP: otro», «APP: cardiopatías». */
    private static String nombreEnPantalla(String seccion, String fieldName) {
        if (SECCION_TOXICOLOGICO.equals(seccion) && APP_OTRO.contains(fieldName)) {
            return SECCION_APP_OTRO;
        }
        return NOMBRE_EN_PANTALLA.getOrDefault(seccion, seccion);
    }

    private static String etiquetaDictamen(String d) {
        return switch (d == null ? "" : d) {
            case "apto" -> "Apto";
            case "no_apto" -> "No apto";
            case "apto_condicionado" -> "Apto condicionado";
            case "apto_restringido" -> "Apto restringido";
            case ExamenService.PENDIENTE_ESTUDIOS -> "Pendiente estudios";
            default -> d == null ? "" : d;
        };
    }

    /**
     * Arma las 10 hojas: lo guardado (WS + tags) como base, y encima lo que haya en el borrador
     * (el borrador siempre gana: es lo mas reciente que escribio el medico).
     */
    public Vista cargar(String nss) {
        String limpio = normalizeNss(nss);
        // Sin la tabla (db/sql/app_domain/examen-inicial.sql sin aplicar) la pantalla abre igual,
        // en modo solo lectura del WS, y avisa que el autoguardado no funciona todavia.
        Optional<Borrador> borrador = Optional.empty();
        Optional<Finalizado> ultimo = Optional.empty();
        boolean tablaBorrador = true;
        try {
            borrador = borradores.buscar(limpio);
            ultimo = borradores.ultimoFinalizado(limpio);
        } catch (org.springframework.dao.DataAccessException ex) {
            tablaBorrador = false;
            log.warn("[examen-inicial] SERV_MED_EXAMEN_BORRADOR no disponible: {}", ex.getMostSpecificCause().getMessage());
        }
        Map<String, String> b = borrador.map(Borrador::datos).orElse(Map.of());

        Map<String, List<ExamItem>> todas = examenService.itemsDeTodas(limpio);
        List<HojaVista> hojas = new ArrayList<>();
        int capturadosTotal = 0;
        int total = 0;
        for (Hoja h : HOJAS) {
            List<SeccionVista> secciones = new ArrayList<>();
            List<String> faltantes = new ArrayList<>();
            List<String> faltaCampos = new ArrayList<>();
            int capturados = 0;
            int n = 0;
            for (String nombre : h.secciones()) {
                List<ExamItem> base = todas.get(nombre);
                if (base == null) {
                    log.warn("[examen-inicial] seccion '{}' no existe en el catalogo del examen", nombre);
                    continue;
                }
                List<ExamItem> items = new ArrayList<>();
                Map<String, String> valores = new LinkedHashMap<>();
                for (ExamItem it : base) {
                    String value = b.containsKey(it.fieldName()) ? b.get(it.fieldName()) : it.value();
                    String obs = it.obsName() != null && b.containsKey(it.obsName()) ? b.get(it.obsName()) : it.obsValue();
                    boolean vacio = value == null || value.isBlank();
                    if (h.numero() == HOJA_PATOLOGICOS && "SINO".equals(it.type())) {
                        // 25-nov-2026 (Word SM, puntos 9-10): todo abre en No y el No lleva «NEGADO» en la
                        // observacion (tambien el No de un examen anterior que no traia texto)
                        if (vacio) {
                            value = "0";
                        }
                        if ("0".equals(value) && it.obsName() != null && (obs == null || obs.isBlank())) {
                            obs = NEGADO;
                        }
                    }
                    if (h.numero() == HOJA_HEREDOFAMILIARES && "SINO".equals(it.type())) {
                        // 25-nov-2026 (SM, revierte C-070 del 10-nov): en heredofamiliares lo normal es No (en
                        // verde) con "NEGADOS". Lo vacio abre asi.
                        if (vacio) {
                            value = "0";
                            if (it.obsName() != null && (obs == null || obs.isBlank()) && !SIN_NEGADOS.contains(nombre)) {
                                obs = NEGADOS;
                            }
                        }
                        // Lo capturado del 10 al 25-nov con C-070: Sí + "NEGADOS" significaba «sin antecedente».
                        // Al reabrirlo se muestra como No + "NEGADOS" (mismo significado con la regla nueva) para
                        // que no aparezca en rojo como si hubiera antecedente. Se guarda asi al finalizar.
                        if ("1".equals(value) && obs != null && obs.trim().toUpperCase().startsWith("NEGAD")) {
                            value = "0";
                        }
                        // todo No sin observacion lleva "NEGADOS", tambien el No de un examen anterior
                        if ("0".equals(value) && it.obsName() != null && (obs == null || obs.isBlank())
                                && !SIN_NEGADOS.contains(nombre)) {
                            obs = NEGADOS;
                        }
                    }
                    items.add(new ExamItem(it.type(), it.label(), it.fieldName(), value, it.obsName(), obs));
                    valores.put(it.fieldName(), value == null ? "" : value);
                    // E-022 (9-nov): un diente vacio es "sano" (asi lo imprime el formato): no es un faltante
                    // Higiene personal y Alimentacion (9-nov tarde): solo titulo en pantalla, no se capturan
                    if ("OCULTO".equals(it.type()) || it.fieldName().startsWith("SERV_MED_DIENTES.DIENTE_")
                            || "SERV_MED_ANT_PATOLOGICOS.HIGIENE_PERSONAL".equals(it.fieldName())
                            || "SERV_MED_ANT_PATOLOGICOS.ALIMENTACION".equals(it.fieldName())
                            // FT-SO-05 (10-nov, decision del usuario): cuestionario opcional, no baja el avance
                            || "OSTEO".equals(it.type())
                            // 11-dic-2026: «¿Desea emitir FT-SO-31?» del modulo Examen medico; el EMNI tiene la suya
                            || "FTSO31".equals(it.type())
                            // C-069: Ishihara tambien es opcional
                            || "ISHIHARA".equals(it.type())
                            // 15-dic-2026: la fecha de la carta solo se pide con la carta en Si (lo valida finalizar)
                            || "CARTA_FECHA".equals(it.type())
                            // 26-nov-2026: las demas pruebas adicionales (FT-SO-08/10/01/14) tambien
                            || com.onest.app.catalog.examen.service.PruebasAdicionales.TIPO_ITEM.equals(it.type())
                            // E-030 (10-nov, Word SM punto 9): FUP puede quedar en blanco (sin partos; punto 7)
                            || CAMPO_FUP.equals(it.fieldName())
                            // C-066: la observacion de cada renglon de Lenguaje es opcional
                            || ExamenService.LENGUAJE_OBS.stream().anyMatch(o -> ("TAG." + o).equals(it.fieldName()))
                            // C-003 / P-056 (20-nov): la especificacion del diagnostico es opcional
                            || ("TAG." + ExamenService.TAG_ESPECIFICACION_DX).equals(it.fieldName())
                            // 7-dic-2026: la nota de exploracion es solo del post incapacidad; el EMNI no la muestra
                            || ("TAG." + ExamenService.TAG_NOTA_EXPLORACION).equals(it.fieldName())
                            // 7-dic-2026: Cintura/Cadera entraron al catalogo de «Exploracion fisica» (examen medico);
                            // el EMNI las captura en sus propios campos (cintura/cadera de signos vitales), no como TAG.*
                            || ("TAG." + DatosGeneralesExamenService.CINTURA).equals(it.fieldName())
                            || ("TAG." + DatosGeneralesExamenService.CADERA).equals(it.fieldName())
                            // 25-nov-2026: la frecuencia en texto del aseo bucal es nueva; no se exige
                            || ("TAG." + ExamenService.TAG_ASEO_BUCAL_FREC).equals(it.fieldName())
                            // Genitales: se captura UNO (masculino o femenino); cuenta abajo como un solo campo
                            || GENITALES.contains(it.fieldName())
                            // fecha de influenza / Td: solo cuenta si la vacuna esta en Si (el Si/No va antes en
                            // la misma seccion, asi que ya esta en valores)
                            || (FECHA_SI_VACUNA.containsKey(it.fieldName())
                                && !"1".equals(valores.get(FECHA_SI_VACUNA.get(it.fieldName()))))) {
                        continue;   // no se captura en pantalla: no cuenta para el avance
                    }
                    n++;
                    if (value != null && !value.isBlank()) {
                        capturados++;
                    } else {
                        faltantes.add(nombreEnPantalla(nombre, it.fieldName()) + " › " + it.label());
                        faltaCampos.add(it.fieldName());
                    }
                }
                if ("Genitales".equals(nombre)) {
                    // antes contaban los dos y el que no aplica quedaba siempre "faltante" (avance en 99%)
                    n++;
                    if (GENITALES.stream().anyMatch(g -> valores.get(g) != null && !valores.get(g).isBlank())) {
                        capturados++;
                    } else {
                        faltantes.add(nombre + " › Masculino o Femenino");
                        faltaCampos.add(GENITALES.iterator().next());
                    }
                }
                if (SECCION_TOXICOLOGICO.equals(nombre)) {
                    // punto 8: las 4 preguntas de «Otro» van en su propio bloque (solo acomodo en pantalla)
                    List<ExamItem> otro = items.stream().filter(x -> APP_OTRO.contains(x.fieldName())).toList();
                    items.removeIf(x -> APP_OTRO.contains(x.fieldName()));
                    secciones.add(new SeccionVista(nombre, items, valores));
                    if (!otro.isEmpty()) {
                        secciones.add(new SeccionVista(SECCION_APP_OTRO, new ArrayList<>(otro), valores));
                    }
                } else {
                    secciones.add(new SeccionVista(NOMBRE_EN_PANTALLA.getOrDefault(nombre, nombre), items, valores));
                }
            }
            hojas.add(new HojaVista(h, secciones, capturados, n, faltantes, faltaCampos));
            capturadosTotal += capturados;
            total += n;
        }

        EmpleadoDto empleado = null;
        Boolean esEmpleado = null;
        boolean candidatoOcr = false;
        try {
            var resp = nssSearchService.findByNss(limpio);
            empleado = resp.map(r -> r.empleado()).orElse(null);
            esEmpleado = resp.map(r -> "EMPLEADO".equals(r.tipo()) && !r.candidatoOcr()).orElse(false);
            candidatoOcr = resp.map(r -> r.candidatoOcr()).orElse(false);
        } catch (RuntimeException ex) {
            log.warn("[examen-inicial] sin ficha del empleado {}: {}", limpio, ex.getMessage());
        }

        Map<String, String> t;
        try {
            t = tags.latestByNssAndTypeSuffix(limpio, "");
        } catch (RuntimeException ex) {
            t = Map.of();
        }

        List<ContactoEmergenciaDto> contactos = new ArrayList<>();
        for (ContactoEmergenciaDto c : contactoEmergenciaService.cargar(limpio)) {
            String p = "contactoEmer";
            String i = String.valueOf(c.indice());
            contactos.add(new ContactoEmergenciaDto(c.indice(),
                    b.getOrDefault(p + "nombre" + i, c.nombre()),
                    b.getOrDefault(p + "apellido_paterno" + i, c.apellidoPaterno()),
                    b.getOrDefault(p + "apellido_materno" + i, c.apellidoMaterno()),
                    b.getOrDefault(p + "parentesco" + i, c.parentesco()),
                    b.getOrDefault(p + "telefono" + i, c.telefono())));
        }

        // Empleos anteriores: borrador > tags del legacy (nombre1..4 = empresa, giro1..4, ...).
        // El WS de lectura no expone SERV_MED_DET_ANT_LABORALES, por eso la base son los tags.
        List<Trabajo> trabajos = new ArrayList<>();
        for (int i = 1; i <= MAX_TRABAJOS; i++) {
            Map<String, String> campos = new LinkedHashMap<>();
            for (CampoTrabajo c : CAMPOS_TRABAJO) {
                String clave = claveTrabajo(i, c.clave());
                String deTag = t.get(("empresa".equals(c.clave()) ? "nombre" : c.clave()) + i);
                campos.put(c.clave(), b.getOrDefault(clave, deTag == null ? "" : deTag.trim()));
            }
            trabajos.add(new Trabajo(i, campos));
        }

        DatosGeneralesExamenDto dg = datosGeneralesExamenService.cargar(limpio);
        DatosGeneralesExamenDto datosGenerales = new DatosGeneralesExamenDto(TIPO_ADMISION,
                b.getOrDefault("spo2", dg.spo2()), b.getOrDefault("cintura", dg.cintura()), b.getOrDefault("cadera", dg.cadera()));

        int hojaActual = borrador.map(Borrador::hojaActual).filter(x -> x >= 1 && x <= HOJAS.size()).orElse(1);
        int avance = total == 0 ? 0 : (int) Math.round(100.0 * capturadosTotal / total);
        // 12-nov-2026: con un solo campo vacio entre cientos el redondeo daba 100% y el aviso decia "Falta: ...".
        // 100% solo cuando no falta nada (E-030: "si falta algo, dira que")
        if (capturadosTotal < total) {
            avance = Math.min(avance, 99);
        }
        Candado candado = avisoActualizacion(candado(limpio, ultimo.isPresent(), esEmpleado));
        // Integracion OCR: si hay solicitud viva para este NSS pasa a EN_CAPTURA y, si nadie la
        // atiende, queda asignada a quien la abre. Si la tiene otro usuario, se avisa (atendidoPorOtro)
        // y finalizar() lo rechaza hasta que la "tome".
        String yo = usuarioActual();
        com.onest.app.integration.ocr.SolicitudExamen solicitud = solicitudService.enCaptura(limpio, yo).orElse(null);
        boolean atendidoPorOtro = solicitud != null && solicitud.atendidoPor() != null
                && !solicitud.atendidoPor().equalsIgnoreCase(yo);
        return new Vista(limpio, empleado, hojas, hojaActual, contactos, trabajos, datosGenerales,
                examenService.firmaGuardada(limpio), borrador.orElse(null),
                ultimo.orElse(null), avance, capturadosTotal, total, tablaBorrador, candado, candidatoOcr,
                solicitud, atendidoPorOtro,
                // Agencia del FT-SO-04 rev. 05: la de la base (solo lectura) y, si no hay, la que
                // elige el medico (borrador > ultima elegida en un examen; vacio = predeterminado)
                documentoService.agencia(limpio, solicitud == null ? null : solicitud.agencia()),
                b.containsKey(CAMPO_AGENCIA) ? b.get(CAMPO_AGENCIA) : documentoService.agenciaCapturada(limpio),
                b.containsKey(CAMPO_TELEFONO) ? b.get(CAMPO_TELEFONO) : documentoService.telefonoSalud(limpio),
                oknoElegidos(limpio, tablaBorrador, b, hojas),
                certificacionCaptura(limpio, tablaBorrador, b, empleado),
                // Motivo del consentimiento (27-nov-2026): borrador > el del ultimo EMNI > Admision
                motivoExamen(b.containsKey(CAMPO_MOTIVO) ? b.get(CAMPO_MOTIVO) : documentoService.motivoCapturado(limpio)));
    }

    /** Codigo 1-5 valido del motivo del examen; cualquier otra cosa (vacio, viejo) = Admision. */
    private static String motivoExamen(String v) {
        String m = v == null ? "" : v.trim();
        return com.onest.app.catalog.examen.service.ExamenDocumentoService.MOTIVOS_CONSENTIMIENTO.containsKey(m) ? m : TIPO_ADMISION;
    }

    /**
     * Captura del FT-SO-31 para la pantalla: lo del ultimo examen finalizado y encima el borrador vivo
     * (un borrador de actualizacion solo trae lo que se toco). Centro vacio = "CEDIS / cuenta".
     */
    private Map<String, String> certificacionCaptura(String nss, boolean tablaBorrador, Map<String, String> b, EmpleadoDto empleado) {
        Map<String, String> out = new LinkedHashMap<>();
        if (tablaBorrador) {
            try {
                borradores.datosUltimoFinalizado(nss).forEach((k, val) -> {
                    if (k.startsWith(PREFIJO_FTSO31)) {
                        out.put(k, val);
                    }
                });
            } catch (org.springframework.dao.DataAccessException ex) {
                log.debug("[examen-inicial] sin finalizado para FT-SO-31: {}", ex.getMostSpecificCause().getMessage());
            }
        }
        b.forEach((k, val) -> {
            if (k.startsWith(PREFIJO_FTSO31)) {
                out.put(k, val);
            }
        });
        String centro = out.get(PREFIJO_FTSO31 + "CENTRO");
        if (centro == null || centro.isBlank()) {
            out.put(PREFIJO_FTSO31 + "CENTRO", certificacion.centroDeTrabajo(empleado == null ? "" : empleado.cuenta()));
        }
        return out;
    }

    /** Aptitudes (o especificaciones) del borrador por indice "0".."9", como las pide CertificacionAptitudService. */
    private static Map<String, String> porIndice(Map<String, String> b, String campo) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < com.onest.app.catalog.examen.service.CertificacionAptitudService.TRABAJOS.size(); i++) {
            m.put(String.valueOf(i), b.getOrDefault(PREFIJO_FTSO31 + campo + i, ""));
        }
        return m;
    }

    /** Si/No elegidos: los del ultimo finalizado (validados contra el texto actual) y encima los del borrador vivo. */
    private Map<String, String> oknoElegidos(String nss, boolean tablaBorrador, Map<String, String> b, List<HojaVista> hojas) {
        Map<String, String> out = new LinkedHashMap<>(tablaBorrador ? oknoDelFinalizado(nss, hojas) : Map.of());
        // un borrador nuevo (actualizacion tras finalizar) solo trae las hojas que se tocaron: lo demas se
        // conserva del finalizado
        out.putAll(oknoDelBorrador(b));
        return out;
    }

    /**
     * E-032 (11-nov-2026): el Si/No de exploracion solo vive en el borrador; al reabrir un examen ya
     * finalizado salia sin marcar. Se toma del ultimo borrador finalizado, pero SOLO en los renglones cuyo
     * texto sigue igual al de ese borrador: si despues se cambio (p. ej. desde Examen medico), esa eleccion
     * ya no corresponde y el renglon se deja como antes (se deduce del texto en la pantalla).
     */
    private Map<String, String> oknoDelFinalizado(String nss, List<HojaVista> hojas) {
        Map<String, String> fin;
        try {
            fin = borradores.datosUltimoFinalizado(nss);
        } catch (org.springframework.dao.DataAccessException ex) {
            return Map.of();
        }
        if (fin.isEmpty()) {
            return Map.of();
        }
        Map<String, String> actuales = new LinkedHashMap<>();
        hojas.forEach(h -> h.secciones().forEach(s -> actuales.putAll(s.valores())));
        Map<String, String> out = new LinkedHashMap<>();
        oknoDelBorrador(fin).forEach((k, sel) -> {
            String campo = k.substring(PREFIJO_OKNO.length());
            String antes = fin.get(campo);
            String ahora = actuales.get(campo);
            if (antes != null && ahora != null && antes.trim().equalsIgnoreCase(ahora.trim())) {
                out.put(k, sel);
            }
        });
        return out;
    }

    private static Map<String, String> oknoDelBorrador(Map<String, String> b) {
        Map<String, String> out = new LinkedHashMap<>();
        b.forEach((k, val) -> {
            if (k.startsWith(PREFIJO_OKNO)) {
                out.put(k, val);
            }
        });
        return out;
    }

    /** Autoguardado sin saber que examen finalizado vio la pantalla (no descarta nada). */
    public boolean guardarBorrador(String nss, int hoja, Map<String, String> datos) {
        return guardarBorrador(nss, hoja, datos, null);
    }

    /**
     * Autoguardado: funde los campos recibidos con el borrador existente y recuerda la hoja.
     *
     * <p>{@code finVisto} = id del ultimo examen finalizado que existia cuando se ABRIO la pantalla (0 si
     * ninguno). Devuelve false, sin error, si el autoguardado es viejo: la pantalla se abrio antes del ultimo
     * finalizar, o sea, es el autoguardado que iba en camino cuando se dio Finalizar (en prod se abrieron
     * borradores 1.6 a 11 s despues). 13-nov-2026: reemplaza al candado de 2 minutos del 9-nov, que dependia
     * de la hora (en prod, por la zona horaria, nunca bloqueo) y le mostraba al usuario «se acaba de
     * finalizar» si reabria el examen para corregirlo. Ahora quien reabre puede capturar de inmediato.
     */
    public boolean guardarBorrador(String nss, int hoja, Map<String, String> datos, Long finVisto) {
        String limpio = normalizeNss(nss);
        // Leer-fusionar-escribir serializado por NSS: al cambiar de hoja el front manda el
        // autoguardado de la hoja que deja y, casi a la vez, el de la que abre; sin esto los dos
        // leian el mismo borrador viejo y el segundo pisaba lo del primero (lo detecto la suite
        // E2E: el peso de Exploracion se perdia). Un solo nodo de Tomcat, basta el candado en JVM.
        synchronized (candadoBorrador(limpio)) {
            Optional<Borrador> vivo = borradores.buscar(limpio);
            // 9-nov: en un examen ya finalizado y bloqueado, mover un boton creaba un borrador NUEVO (lo vio el
            // usuario con 62159808518). Si no hay borrador abierto y el candado esta cerrado, no se crea nada.
            // Solo se revisa al ir a crear: un borrador abierto es un examen en captura.
            if (vivo.isEmpty()) {
                // Autoguardado viejo (la pantalla se abrio antes del ultimo finalizar): se descarta en silencio
                if (finVisto != null && borradores.idUltimoFinalizado(limpio) > finVisto) {
                    log.info("[examen-inicial] autoguardado de {} descartado: la pantalla se abrio antes del ultimo finalizar", limpio);
                    return false;
                }
                // C-068 (10-nov) quito el candado de la pantalla y de finalizar: actualizar un inicial ya
                // finalizado es valido. Aqui se quedaba el candado viejo y rechazaba (400) cada autoguardado
                // del examen reabierto: la pantalla dejaba capturar y al salir no habia nada (E-032, 11-nov).
            }
            Map<String, String> fusion = new LinkedHashMap<>(vivo.map(Borrador::datos).orElse(Map.of()));
            if (datos != null) {
                datos.forEach((k, v) -> {
                    if (k != null && !k.isBlank() && !"nss".equals(k) && !"_csrf".equals(k)) {
                        fusion.put(k, v == null ? "" : v);
                    }
                });
            }
            int h = hoja < 1 || hoja > HOJAS.size() ? 1 : hoja;
            borradores.guardar(limpio, h, fusion, usuarioActual());
            return true;
        }
    }

    private final java.util.concurrent.ConcurrentHashMap<String, Object> candadosBorrador = new java.util.concurrent.ConcurrentHashMap<>();

    private Object candadoBorrador(String nss) {
        return candadosBorrador.computeIfAbsent(nss, k -> new Object());
    }

    /**
     * Finaliza: reparte el borrador entre los mismos destinos que usa el modulo Examen medico y
     * cierra el borrador. Devuelve el mensaje del WS.
     */
    public String finalizar(String nss, String firma) {
        String limpio = normalizeNss(nss);
        Borrador borrador = borradores.buscar(limpio)
                // 17-nov-2026: el caso real era un segundo clic despues de finalizar (o finalizar desde otra pestana):
                // el mensaje lo dice para que no parezca que se perdio la captura
                .orElseThrow(() -> new IllegalArgumentException(
                        "No hay borrador abierto: el examen ya se finalizó (o no se ha capturado nada). Recarga la pantalla."));
        Map<String, String> b = borrador.datos();

        // El candado se vuelve a evaluar aqui, no solo en pantalla
        // C-068 (10-nov, Word SM punto 4): ya no se bloquea finalizar a un empleado con examen previo
        // (SM manda actualizaciones periodicas por aqui); en pantalla queda como aviso (avisoActualizacion).
        // Solo quien tiene asignada la solicitud puede finalizar (dos usuarios sobre el mismo examen)
        try {
            String yo = usuarioActual();
            solicitudes.activaPorNss(limpio).ifPresent(sol -> {
                if (sol.atendidoPor() != null && !sol.atendidoPor().equalsIgnoreCase(yo)) {
                    throw new IllegalArgumentException("Este examen lo está atendiendo " + sol.atendidoPor()
                            + ". Si debes continuarlo tú, usa «Tomar examen» en la pantalla.");
                }
            });
        } catch (org.springframework.dao.DataAccessException ex) {
            log.debug("[examen-inicial] sin tabla de solicitudes: {}", ex.getMostSpecificCause().getMessage());
        }

        String dictamen = b.getOrDefault("SERV_MED_RESULTADO_EXAMEN.DICTAMEN", "");
        if (dictamen.isBlank()) {
            throw new IllegalArgumentException("Selecciona el resultado del examen (hoja 10) antes de finalizar");
        }
        // 14-dic-2026 (usuario): de «Pendiente estudios» se puede pasar a otro dictamen, pero NO al reves. Si la
        // solicitud de OCR de esta persona ya se cerro con un dictamen final (Apto, Apto condicionado, etc.) y no hay
        // una solicitud nueva abierta, no se vuelve a finalizar como pendiente: OCR ya tiene el final (caso del 08/12,
        // Apto condicionado 18:13 -> Pendiente 18:27). Una solicitud nueva de OCR (nuevo proceso) si lo permite.
        if (ExamenService.PENDIENTE_ESTUDIOS.equals(dictamen.trim())) {
            try {
                if (solicitudes.activaPorNss(limpio).isEmpty()) {
                    solicitudes.ultimaFinalizadaPorNss(limpio)
                            .filter(sol -> sol.dictamen() != null && !sol.dictamen().isBlank()
                                    && !ExamenService.PENDIENTE_ESTUDIOS.equals(sol.dictamen()))
                            .ifPresent(sol -> {
                                throw new IllegalArgumentException("No se puede cambiar a «Pendiente estudios»: este examen ya se"
                                        + " finalizó como «" + etiquetaDictamen(sol.dictamen()) + "» y ese dictamen ya se le envió a OCR."
                                        + " Solo se puede pasar de «Pendiente estudios» a otro dictamen, no al revés.");
                            });
                }
            } catch (org.springframework.dao.DataAccessException ex) {
                log.debug("[examen-inicial] sin tabla de solicitudes: {}", ex.getMostSpecificCause().getMessage());
            }
        }
        // Regla del PO (misma que en el modulo general): dictamen sin diagnostico ICD no se guarda
        if (b.getOrDefault("SERV_MED_DIAGNOSTICO.OBSERVACIONES", "").isBlank()) {
            throw new IllegalArgumentException("Captura el diagnóstico desde el catálogo ICD (hoja 10) antes de finalizar");
        }
        // 30-dic-2026 (SM): el No apto omite las secciones de captura (resp. 1: Osteomuscular incluido) pero pide el
        // motivo por escrito (resp. 2). Va en las Observaciones del resultado, que el FT-SO-04 imprime bajo «Si no es
        // apto ... cite las anormalidades descalificantes».
        boolean noApto = ExamenService.NO_APTO.equals(dictamen.trim());
        if (noApto && b.getOrDefault("SERV_MED_RESULTADO_EXAMEN.OBSERVACIONES", "").isBlank()) {
            throw new IllegalArgumentException("Con dictamen «No apto» escribe el motivo en las Observaciones del resultado (hoja 10)"
                    + " antes de finalizar");
        }
        // FT-SO-31 (13-nov-2026): la pregunta se contesta siempre (Sí o N/A) y con Sí el dictamen va completo.
        // Se valida ANTES del WS: si no, el examen quedaba guardado y el dictamen sin expedir.
        String emitir = b.getOrDefault(CAMPO_EMITIR, "").trim();
        if (!"SI".equals(emitir) && !"NA".equals(emitir)) {
            throw new IllegalArgumentException("Contesta «¿Desea emitir dictamen de certificación de aptitud médica laboral?» "
                    + "en Plan terapéutico (hoja 10) antes de finalizar");
        }
        // 15-dic-2026 (SM): carta compromiso marcada Si = Fecha de cumplimiento obligatoria. Antes del WS, por lo mismo
        String errorCarta = ExamenService.errorCartaFecha(b.get("TAG." + ExamenService.TAG_CARTA_COMPROMISO),
                b.get("TAG." + ExamenService.TAG_CARTA_FECHA));
        if (errorCarta != null) {
            throw new IllegalArgumentException(errorCarta + " Está en Pruebas adicionales y junto al dictamen (hoja 10).");
        }
        // 15-dic-2026 (SM, opcion c): no se finaliza con el Osteomuscular incompleto. Antes del WS, como la carta.
        String errorOsteoReal = examenService.errorOsteoIncompleto(limpio,
                b.get(com.onest.app.catalog.examen.service.Osteomuscular.CAMPO));
        String errorOsteo = noApto ? null : errorOsteoReal;
        // 30-dic-2026 (usuario): el impreso de una hoja es solo para el No apto que SI omitio secciones; capturado
        // completo se imprime completo. La pantalla manda si quedaron campos vacios (CAMPO_INCOMPLETO) y aqui se suma
        // el Osteomuscular. La marca la lee el impreso (formato-emle :: ftso04); examenes anteriores no la tienen.
        boolean noAptoCorto = noApto && ("1".equals(b.get(CAMPO_INCOMPLETO)) || errorOsteoReal != null);
        if (errorOsteo != null) {
            throw new IllegalArgumentException(errorOsteo + " Está al final de la hoja 8 (Columna y piel).");
        }
        if ("SI".equals(emitir)) {
            try {
                certificacion.validar(porIndice(b, "APTITUD_"), porIndice(b, "ESPECIFICAR_"));
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("Dictamen de certificación (hoja 10): " + ex.getMessage());
            }
        }

        // 1) WS Servcio/Medico: claves del catalogo + empleos anteriores como trabajos[i].campo
        Set<String> clavesWs = ExamenService.clavesEscritura();
        Map<String, String> camposWs = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : b.entrySet()) {
            // "TAG.*" (Oidos, 13-oct-2026): examenService.guardar los separa y escribe en SERV_MED_TAG
            if (clavesWs.contains(e.getKey()) || e.getKey().endsWith(".DICTAMEN") || e.getKey().startsWith("TAG.")) {
                camposWs.put(e.getKey(), e.getValue());
            }
        }
        Map<String, String> tagsTrabajo = new LinkedHashMap<>();
        for (int i = 1; i <= MAX_TRABAJOS; i++) {
            boolean vacio = true;
            for (CampoTrabajo c : CAMPOS_TRABAJO) {
                String v = b.getOrDefault(claveTrabajo(i, c.clave()), "");
                if (!v.isBlank()) {
                    vacio = false;
                }
            }
            if (vacio) {
                continue;
            }
            int idx = i - 1;
            // El WS no tiene columna para el nombre de la empresa: "nombre" ahi es el numero de trabajo
            camposWs.put("trabajos[" + idx + "].nombre", String.valueOf(i));
            for (CampoTrabajo c : CAMPOS_TRABAJO) {
                String v = b.getOrDefault(claveTrabajo(i, c.clave()), "");
                if (!"empresa".equals(c.clave())) {
                    camposWs.put("trabajos[" + idx + "]." + c.clave(), v);
                }
                // tags del legacy (nombre{i} = empresa): es lo que el documento impreso lee
                tagsTrabajo.put(("empresa".equals(c.clave()) ? "nombre" : c.clave()) + i, v);
            }
        }
        String firmaFinal = firma != null && !firma.isBlank() ? firma : null;
        // El tag de tipo se escribe ANTES del guardado para que la foto del historico lo lleve. El motivo del
        // consentimiento (27-nov-2026) tambien: el formato sigue siendo el inicial (tipo 1), solo cambia lo subrayado
        tags.upsert(limpio, com.onest.app.catalog.examen.service.ExamenDocumentoService.TAG_MOTIVO,
                motivoExamen(b.get(CAMPO_MOTIVO)), "PERMISO_EXAMEN", usuarioActual());
        tags.upsert(limpio, TAG_NOAPTO_CORTO, noAptoCorto ? "1" : "", "PERMISO_EXAMEN", usuarioActual());
        datosGeneralesExamenService.guardarDesdeInicial(limpio, Map.of("tipoExamen", TIPO_ADMISION,
                "spo2", b.getOrDefault("spo2", ""), "cintura", b.getOrDefault("cintura", ""), "cadera", b.getOrDefault("cadera", "")));
        String proceso = examenService.guardar(limpio, camposWs, firmaFinal, ExamenHistoricoRepository.ORIGEN_INICIAL);

        // 2) SERV_MED_TAG: tipo Admision + SpO2/cintura/cadera ya se escribieron antes del guardado (arriba)

        // 3) Contactos de emergencia: solo si la hoja 1 se toco (el servicio pisa los 15 campos)
        if (b.keySet().stream().anyMatch(k -> k.startsWith("contactoEmer"))) {
            Map<String, String> contactos = new LinkedHashMap<>();
            b.forEach((k, v) -> {
                if (k.startsWith("contactoEmer")) {
                    contactos.put(k, v);
                }
            });
            contactoEmergenciaService.guardar(limpio, contactos);
        }

        // 4) Tags de antecedentes laborales que lee el impreso (resumen + 4 empleos)
        String usuario = usuarioActual();
        copiarTag(b, "SERV_ANTECEDENTESLAB.edad_inicio_laboral", "edad_inicio_laborar", limpio, usuario);
        copiarTag(b, "SERV_ANTECEDENTESLAB.cantidad_trabajos", "cantidad_trabajos", limpio, usuario);
        copiarTag(b, "SERV_ANTECEDENTESLAB.pension", "pension", limpio, usuario);
        tagsTrabajo.forEach((type, v) -> tags.upsert(limpio, type, v, "HISTORIA_LABORAL", usuario));

        // 5) Agencia elegida por el medico (solo cuando la base no la trae: la ficha no pinta el
        // selector en otro caso). Mismo grupo que el tipo de examen: es dato del encabezado.
        String agenciaElegida = b.getOrDefault(CAMPO_AGENCIA, "").trim();
        if (!agenciaElegida.isEmpty()) {
            tags.upsert(limpio, com.onest.app.catalog.examen.service.ExamenDocumentoService.TAG_AGENCIA,
                    agenciaElegida, "PERMISO_EXAMEN", usuario);
        }

        // 6) Telefono actualizado del trabajador: solo Portal Salud, el biometrico no se toca
        String telefono = b.getOrDefault(CAMPO_TELEFONO, "").trim();
        if (!telefono.isEmpty()) {
            tags.upsert(limpio, com.onest.app.catalog.examen.service.ExamenDocumentoService.TAG_TELEFONO,
                    telefono, "PERMISO_EXAMEN", usuario);
        }

        // 7) FT-SO-31: con Sí se expide (fecha de hoy, vigencia 1 año, queda en su historial) y se liga al
        // EMNI para que salga en el impreso; con N/A se desliga (un EMNI anterior pudo haber dicho Sí)
        if ("SI".equals(emitir)) {
            String id = certificacion.expedir(limpio, porIndice(b, "APTITUD_"), porIndice(b, "ESPECIFICAR_"),
                    b.getOrDefault(PREFIJO_FTSO31 + "CENTRO", ""));
            certificacion.ligarEmni(limpio, id);
        } else {
            certificacion.ligarEmni(limpio, "");
        }

        borradores.finalizar(limpio, usuario);
        eventos.publishEvent(new ExamenInicialFinalizado(limpio, dictamen.trim()));
        return proceso;
    }

    private void copiarTag(Map<String, String> b, String claveBorrador, String type, String nss, String usuario) {
        if (b.containsKey(claveBorrador)) {
            tags.upsert(nss, type, b.get(claveBorrador), "HISTORIA_LABORAL", usuario);
        }
    }

    public static String claveTrabajo(int indice, String campo) {
        return "trabajo" + indice + "." + campo;
    }

    private String normalizeNss(String nss) {
        if (nss == null || nss.isBlank()) {
            throw new IllegalArgumentException("El NSS es obligatorio");
        }
        return nss.trim();
    }

    private String usuarioActual() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a == null || a.getName() == null ? "SISTEMA" : a.getName();
    }
}
