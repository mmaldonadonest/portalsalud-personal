package com.onest.app.catalog.expediente.client;

import com.onest.app.catalog.expediente.client.dto.BiowsConsultaAltaRequest;
import com.onest.app.catalog.expediente.client.dto.BiowsConsultaReporteRequest;
import com.onest.app.catalog.expediente.client.dto.BiowsConsultaReporteResponse;
import com.onest.app.catalog.expediente.client.dto.BiowsConsultasRequest;
import com.onest.app.catalog.expediente.client.dto.BiowsConsultasResponse;
import com.onest.app.catalog.expediente.client.dto.BiowsIcd;
import com.onest.app.catalog.expediente.client.dto.BiowsIcdRequest;
import com.onest.app.catalog.expediente.client.dto.BiowsProcesoResponse;
import com.onest.app.catalog.expediente.dto.ConsultaDetalleDto;
import com.onest.app.catalog.expediente.dto.ConsultaDto;
import com.onest.app.catalog.expediente.dto.ConsultaReporteDto;
import com.onest.app.catalog.expediente.dto.IcdDto;
import com.onest.app.catalog.examen.client.BiowsRechazoException;
import com.onest.app.config.BiowsProperties;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Implementacion del gateway del expediente contra el WS ORDS.
 * Replica app::showConsults() de php-old/app/app.php. Reusa el RestClient de biows.
 */
@Component
public class BiowsExpedienteClient implements ExpedienteClient {

    private static final Logger log = LoggerFactory.getLogger(BiowsExpedienteClient.class);
    private static final String PATH_CONSULTAS = "/Servcio/conuslta_medica_usuario";
    // 24-dic-2026: clon de Servcio/consulta con MOTIVO/EXPLORACION/DIAGNOSTICO/TRATAMIENTO de 4000 (el original
    // los copia a variables de 500 y con una nota mas larga hacia ROLLBACK y contestaba 200 «Error al proceso de
    // insercion»: la consulta se perdia sin aviso). Lo crea docs/script-prod/consulta-alta-v2-4000-24dic.sql,
    // que debe correrse ANTES de instalar un WAR con este cambio.
    private static final String PATH_CONSULTA_ALTA = "/Servcio/consulta_v2";
    private static final String PATH_ICD = "/Servcio/indice";
    private static final String PATH_REPORTE_FECHA = "/Servcio/consulta_medica_fecha";

    private final RestClient biowsRestClient;
    private final BiowsProperties properties;

    public BiowsExpedienteClient(RestClient biowsRestClient, BiowsProperties properties) {
        this.biowsRestClient = biowsRestClient;
        this.properties = properties;
    }

    @Override
    public List<ConsultaDto> findConsultas(String nss) {
        BiowsConsultasResponse response = fetchConsultas(nss);
        if (response == null || response.datos() == null) {
            return List.of();
        }
        // Sin consultas, el WS regresa un objeto "sin datos" (Proceso/Estado/Mensaje) DENTRO de Datos
        // en vez de un arreglo vacio: sin id_consulta, se pintaba como un renglon vacio con boton
        // "Ver". Mismo filtro que Incapacidades, Accidentes y Antidoping (12-oct-2026).
        return response.datos().stream()
                .filter(d -> d.idConsulta() != null && !d.idConsulta().isBlank())
                .map(d -> new ConsultaDto(d.idConsulta(), d.fechaConsulta(), d.tipoConsulta(), d.areaAccidente(), d.causa()))
                .toList();
    }

    @Override
    public Optional<ConsultaDetalleDto> findConsultaDetail(String nss, String idConsulta) {
        BiowsConsultasResponse response = fetchConsultas(nss);
        if (response == null || response.datos() == null || idConsulta == null) {
            return Optional.empty();
        }
        return response.datos().stream()
                .filter(d -> idConsulta.equals(d.idConsulta()))
                .findFirst()
                .map(BiowsExpedienteClient::toDetalle);
    }

    @Override
    public String crearConsulta(BiowsConsultaAltaRequest request) {
        log.info("[biows] POST {}{} NSS={}", properties.baseUrl(), PATH_CONSULTA_ALTA, request.nss());
        BiowsProcesoResponse response;
        try {
            response = biowsRestClient.post()
                    .uri(PATH_CONSULTA_ALTA)
                    .body(request)
                    .retrieve()
                    .body(BiowsProcesoResponse.class);
        } catch (org.springframework.web.client.RestClientResponseException ex) {
            // p. ej. 404 si se instalo el WAR sin crear antes Servcio/consulta_v2: que se vea el motivo
            log.error("[biows] alta de consulta NSS={} HTTP {}: {}", request.nss(), ex.getStatusCode().value(),
                    recortar(ex.getResponseBodyAsString()));
            throw new BiowsRechazoException("No se guardó la consulta: el servicio de consultas respondió HTTP "
                    + ex.getStatusCode().value() + ". Avisa a sistemas.");
        }

        if (response == null || response.datos() == null || response.datos().isEmpty()) {
            return "";
        }
        BiowsProcesoResponse.Dato d = response.datos().get(0);
        // El WS contesta HTTP 200 tambien cuando falla: Proceso = «Error al proceso de insercion» y en Data el
        // error de Oracle (ya hizo ROLLBACK). Antes ese texto se mostraba como si se hubiera guardado, se abria
        // el impreso («No existe la consulta») y quedaban nota/ECD/pase en SERV_MED_TAG sin consulta (24-dic-2026).
        if (rechazada(d)) {
            log.error("[biows] alta de consulta RECHAZADA por ORDS NSS={} proceso={} data={}",
                    request.nss(), d.proceso(), recortar(d.data()));
            String motivo = d.data() != null && d.data().trim().startsWith("ORA-") ? " (" + recortar(d.data().trim()) + ")" : "";
            throw new BiowsRechazoException("No se guardó la consulta: " + (d.proceso() == null ? "error del servicio" : d.proceso().trim())
                    + motivo + ". Revisa los textos y vuelve a guardar; si se repite, avisa a sistemas.");
        }
        return d.proceso();
    }

    /** true si el WS de alta respondio su mensaje de error (en ambos casos Estado = 100, no sirve para distinguir). */
    static boolean rechazada(BiowsProcesoResponse.Dato d) {
        String proceso = d.proceso() == null ? "" : d.proceso().trim().toLowerCase(java.util.Locale.ROOT);
        String data = d.data() == null ? "" : d.data().trim();
        return proceso.startsWith("error") || data.startsWith("ORA-");
    }

    private static String recortar(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 300 ? s.substring(0, 300) + "..." : s;
    }

    @Override
    public List<IcdDto> buscarIcd(String texto) {
        log.info("[biows] POST {}{} variable={}", properties.baseUrl(), PATH_ICD, texto);
        List<BiowsIcd> response = biowsRestClient.post()
                .uri(PATH_ICD)
                .body(new BiowsIcdRequest(texto))
                .retrieve()
                .body(new ParameterizedTypeReference<List<BiowsIcd>>() { });

        if (response == null) {
            return List.of();
        }
        // Filtra filas sin contenido real (ej. cuando el WS responde un array con un objeto de
        // error en vez del catalogo esperado - clave_id/nombre_clave llegan null en ambos).
        return response.stream()
                .map(i -> new IcdDto(i.claveId(), i.nombreClave()))
                .filter(d -> hasText(d.claveId()) || hasText(d.nombreClave()))
                .toList();
    }

    @Override
    public List<ConsultaReporteDto> reportePorFecha(String fechaInicial, String fechaFinal) {
        log.info("[biows] POST {}{} {} - {}", properties.baseUrl(), PATH_REPORTE_FECHA, fechaInicial, fechaFinal);
        BiowsConsultaReporteResponse response = biowsRestClient.post()
                .uri(PATH_REPORTE_FECHA)
                .body(new BiowsConsultaReporteRequest(fechaInicial, fechaFinal))
                .retrieve()
                .body(BiowsConsultaReporteResponse.class);

        if (response == null || response.datos() == null) {
            return List.of();
        }
        return response.datos().stream().map(BiowsExpedienteClient::toReporte).toList();
    }

    private static ConsultaReporteDto toReporte(BiowsConsultaReporteResponse.Dato d) {
        return new ConsultaReporteDto(
                d.idConsulta(), d.fechaConsulta(), d.nss(), d.nombre(), d.rfc(), d.curp(),
                d.genero(), d.edad(), d.cuenta(),
                d.tipoConsulta(), d.areaAccidente(), d.areaInvolucrada(), d.causa(), d.diagnostico());
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private BiowsConsultasResponse fetchConsultas(String nss) {
        log.info("[biows] POST {}{} NSS={}", properties.baseUrl(), PATH_CONSULTAS, nss);
        return biowsRestClient.post()
                .uri(PATH_CONSULTAS)
                .body(new BiowsConsultasRequest(nss))
                .retrieve()
                .body(BiowsConsultasResponse.class);
    }

    private static ConsultaDetalleDto toDetalle(BiowsConsultasResponse.Dato d) {
        return new ConsultaDetalleDto(
                d.idConsulta(), d.fechaConsulta(), d.tipoConsulta(), d.areaAccidente(),
                d.areaInvolucrada(), d.causa(), d.peso(), d.talla(), d.imc(), d.fc(), d.fr(),
                d.ta(), d.temperatura(), d.motivo(), d.exploracion(), d.diagnostico(),
                d.tratamiento(), d.consultaRelacionada(), d.firmaDigital()
        );
    }
}
