package com.zolea.backend;

import com.zolea.backend.models.Client;
import com.zolea.backend.models.Resort;
import com.zolea.backend.security.JwtUtil;
import com.zolea.backend.security.UserPrincipal;
import com.zolea.backend.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * El contacto público del balneario (GH-98): el teléfono o WhatsApp y el email que carga el
 * administrador en Mi balneario. Son opcionales y públicos: van en la Ficha y al pie de los emails.
 */
@AutoConfigureMockMvc
@DisplayName("Mi balneario — el teléfono y el email de contacto")
class ResortContactTest extends IntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtUtil jwtUtil;

    private Resort resort;
    private Client admin;

    @BeforeEach
    void setUp() {
        resort = aResort();
        admin = anAdminOf(resort);
        syncWithDatabase();
    }

    private ResultActions saveContact(String phone, String email) throws Exception {
        return mockMvc.perform(put("/api/resorts/my")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + jwtUtil.generateToken(UserPrincipal.de(admin)))
                .content("""
                        {"name":"%s","location":"%s","description":"","amenityIds":[],
                         "contactPhone":%s,"contactEmail":%s}"""
                        .formatted(resort.getName(), resort.getLocation(), json(phone), json(email))));
    }

    private static String json(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }

    private Resort reload() {
        syncWithDatabase();
        return resortRepository.findById(resort.getIdResort()).orElseThrow();
    }

    @Test
    @DisplayName("se guardan y se ven en la Ficha, sin iniciar sesión")
    void contact_isSavedAndPublic() throws Exception {
        saveContact("+54 9 223 555-0100", "hola@playa.test")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resort.contactPhone").value("+54 9 223 555-0100"))
                .andExpect(jsonPath("$.resort.contactEmail").value("hola@playa.test"));

        syncWithDatabase();
        mockMvc.perform(get("/api/resorts/" + resort.getIdResort()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contactPhone").value("+54 9 223 555-0100"))
                .andExpect(jsonPath("$.contactEmail").value("hola@playa.test"));
    }

    @Test
    @DisplayName("vacíos o sin mandar, se borran: quedan en null")
    void emptyContact_isCleared() throws Exception {
        saveContact("+54 9 223 555-0100", "hola@playa.test").andExpect(status().isOk());

        saveContact("  ", null).andExpect(status().isOk());

        Resort saved = reload();
        assertThat(saved.getContactPhone()).isNull();
        assertThat(saved.getContactEmail()).isNull();
    }

    @Test
    @DisplayName("sin cargar, la Ficha no los inventa con los datos de la cuenta del administrador")
    void noContact_isNotReplacedByTheAdminAccount() throws Exception {
        mockMvc.perform(get("/api/resorts/" + resort.getIdResort()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contactPhone").isEmpty())
                .andExpect(jsonPath("$.contactEmail").isEmpty());
    }

    @Test
    @DisplayName("un email de contacto inválido responde 400 con el campo marcado y no guarda nada")
    void invalidEmail_is400() throws Exception {
        saveContact(null, "no-es-un-email")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos.contactEmail").value("Escribí un email válido."));

        assertThat(reload().getContactEmail()).isNull();
    }

    @Test
    @DisplayName("un teléfono con letras responde 400 con el campo marcado")
    void invalidPhone_is400() throws Exception {
        saveContact("llamame", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos.contactPhone").exists());
    }
}
