package com.fidegresa.complaint;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fidegresa.mail.MailGateway;
import com.fidegresa.repository.ComplaintRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Libro de Reclamaciones: hoja con número correlativo, plazo de 15 días hábiles y copias por correo. */
@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:fidegresa_complaints;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;"
        + "DEFAULT_NULL_ORDERING=HIGH;NON_KEYWORDS=USER,VALUE;DB_CLOSE_DELAY=-1",
        "app.public.client-ip-header=X-Test-Ip", "app.complaints.email=equipo@fidegresa.test"})
@AutoConfigureMockMvc
class ComplaintTest {
    private static final String URL = "/api/v1/public/complaints";

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper mapper;
    @Autowired
    MailGateway gateway;
    @Autowired
    ComplaintRepository complaints;

    @Test
    void registraElReclamoConSuNumeroYEnviaLasCopias() throws Exception {
        String email = "reclamo." + UUID.randomUUID().toString().substring(0, 6) + "@cafe.pe";
        Map<String, Object> body = body("reclamo", email);
        body.put("amount", 49);
        JsonNode saved = submit(body);
        String code = saved.get("code").asText();
        assertThat(code).matches(LocalDate.now(ZoneId.of("America/Lima")).getYear() + "-\\d{6}");
        assertThat(saved.get("type").asText()).isEqualTo("RECLAMO");
        assertThat(saved.get("typeLabel").asText()).isEqualTo("Reclamo");
        assertThat(LocalDate.parse(saved.get("responseDueBy").asText()))
                .isEqualTo(ComplaintService.addBusinessDays(LocalDate.now(ZoneId.of("America/Lima")), 15));
        var stored = complaints.findAll().stream().filter(c -> c.getEmail().equals(email)).findFirst().orElseThrow();
        assertThat(stored.getCode()).isEqualTo(code);
        assertThat(stored.getDocumentNumber()).isEqualTo("20123456789");
        assertThat(stored.getPlanId()).isEqualTo("crece");
        assertThat(stored.getAmount()).isEqualByComparingTo("49.00");
        assertThat(stored.getStatus()).isEqualTo("RECIBIDO");

        MailGateway.Mail copy = awaitMail(email);
        assertThat(copy.subject()).isEqualTo("Fidegresa · Recibimos tu reclamo N.° " + code);
        assertThat(copy.text()).contains("15 días hábiles").contains("INDECOPI").contains("No me llegan los correos");
        assertThat(copy.html()).doesNotContain("<script>").contains("&lt;script&gt;");
        MailGateway.Mail team = awaitMail("equipo@fidegresa.test");
        assertThat(team.subject()).contains("Reclamo N.° " + code);
    }

    @Test
    void cancelacionYComentarioPidenMenosDatos() throws Exception {
        Map<String, Object> cancel = body("CANCELACION", "cancela@cafe.pe");
        cancel.remove("address");
        cancel.remove("amount");
        assertThat(submit(cancel).get("typeLabel").asText()).isEqualTo("Solicitud de cancelación");
        assertThat(awaitMail("cancela@cafe.pe").text()).contains("te confirmará por correo la cancelación");

        Map<String, Object> comment = body("COMENTARIO", "comenta@cafe.pe");
        comment.remove("address");
        comment.remove("request");
        comment.remove("planId");
        assertThat(submit(comment).get("typeLabel").asText()).isEqualTo("Comentario o sugerencia");
    }

    @Test
    void validaLaHoja() throws Exception {
        expectBadRequest(with("type", "OTRO"), "Elige el tipo de solicitud.");
        expectBadRequest(with("fullName", " "), "Escribe tu nombre completo.");
        expectBadRequest(with("documentType", "LIBRETA"), "Elige el tipo de documento.");
        Map<String, Object> dni = with("documentType", "DNI");
        dni.put("documentNumber", "1234567");
        expectBadRequest(dni, "El DNI debe tener 8 dígitos.");
        expectBadRequest(with("documentNumber", "99123456789"), "El RUC debe tener 11 dígitos y empezar con 10 o 20.");
        expectBadRequest(with("email", "cafe@"), "Escribe un correo válido.");
        expectBadRequest(with("phone", "12"), "Escribe un teléfono válido.");
        expectBadRequest(with("address", ""), "Escribe tu domicilio o el de tu negocio.");
        expectBadRequest(with("planId", "gratis"), "Elige un plan válido.");
        expectBadRequest(with("amount", -1), "El monto debe estar entre S/ 0.00 y S/ 99,999.99.");
        expectBadRequest(with("amount", 1.234), "El monto puede tener hasta 2 decimales.");
        expectBadRequest(with("detail", "Muy mal"), "Cuéntanos el detalle con un poco más de información.");
        expectBadRequest(with("request", ""), "Escribe qué solicitas.");
        expectBadRequest(with("consent", false), "Acepta el tratamiento de tus datos para registrar tu solicitud.");
    }

    @Test
    void cuentaSoloDiasHabiles() {
        LocalDate friday = LocalDate.of(2026, 11, 27);
        assertThat(ComplaintService.addBusinessDays(friday, 1)).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(ComplaintService.addBusinessDays(friday, 15)).isEqualTo(LocalDate.of(2026, 12, 18));
        assertThat(ComplaintService.code(2026, 7)).isEqualTo("2026-000007");
    }

    // ---------- apoyo ----------

    private static Map<String, Object> body(String type, String email) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", type);
        body.put("fullName", "Rosa Vega <script>");
        body.put("documentType", "RUC");
        body.put("documentNumber", "20123456789");
        body.put("email", email);
        body.put("phone", "+51 987 654 321");
        body.put("address", "Av. Larco 812, Miraflores");
        body.put("businessName", "Café de la Plaza");
        body.put("planId", "crece");
        body.put("detail", "No me llegan los correos de bienvenida a mis clientes desde ayer.");
        body.put("request", "Que lo revisen y me confirmen cuando esté solucionado.");
        body.put("consent", true);
        return body;
    }

    private static Map<String, Object> with(String key, Object value) {
        Map<String, Object> body = body("RECLAMO", "valida@cafe.pe");
        body.put(key, value);
        return body;
    }

    private JsonNode submit(Map<String, Object> body) throws Exception {
        return mapper.readTree(mvc.perform(post(URL).header("X-Test-Ip", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    }

    private void expectBadRequest(Map<String, Object> body, String message) throws Exception {
        mvc.perform(post(URL).header("X-Test-Ip", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(message));
    }

    private MailGateway.Mail awaitMail(String to) throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            var found = gateway.recent().stream().filter(mail -> mail.to().equals(to)).findFirst();
            if (found.isPresent()) return found.get();
            Thread.sleep(50);
        }
        throw new AssertionError("No llegó el correo a " + to);
    }
}
