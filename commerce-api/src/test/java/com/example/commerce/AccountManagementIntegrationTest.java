package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.dto.AuthResponseDTO;
import com.example.commerce.dto.RegisterRequestDTO;
import com.example.commerce.repository.NotificationOutboxRepository;
import com.example.commerce.repository.PasswordResetTokenRepository;
import com.example.commerce.repository.UserRepository;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:account_management_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
class AccountManagementIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordResetTokenRepository passwordResetTokenRepository;
    @Autowired private NotificationOutboxRepository notificationOutboxRepository;

    @Test
    void managesProfileAndInvalidatesSessionsAfterPasswordChanges() throws Exception {
        String email = "account-" + UUID.randomUUID() + "@example.com";
        AuthResponseDTO auth = register(email);

        mockMvc.perform(get("/api/account").header("Authorization", "Bearer " + auth.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.email").value(email))
            .andExpect(jsonPath("$.displayName").value(""));

        mockMvc.perform(put("/api/account")
                .header("Authorization", "Bearer " + auth.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"displayName":"  Casey Customer  "}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.displayName").value("Casey Customer"));

        MvcResult changeResult = mockMvc.perform(put("/api/account/password")
                .header("Authorization", "Bearer " + auth.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"currentPassword":"Password123!","newPassword":"NewPassword123!"}
                    """))
            .andExpect(status().isOk())
            .andReturn();
        AuthResponseDTO changed = objectMapper.readValue(changeResult.getResponse().getContentAsString(), AuthResponseDTO.class);

        mockMvc.perform(get("/api/account").header("Authorization", "Bearer " + auth.token()))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/account").header("Authorization", "Bearer " + changed.token()))
            .andExpect(status().isOk());
    }

    @Test
    void resetLinkIsOneTimeAndInvalidatesPriorSessions() throws Exception {
        String email = "reset-" + UUID.randomUUID() + "@example.com";
        AuthResponseDTO auth = register(email);

        mockMvc.perform(post("/api/auth/password-reset")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new com.example.commerce.dto.PasswordResetRequestDTO(email))))
            .andExpect(status().isAccepted());
        mockMvc.perform(post("/api/auth/password-reset")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"email":"unknown@example.com"}
                    """))
            .andExpect(status().isAccepted());

        var resetEmail = notificationOutboxRepository.findAll().stream()
            .filter(entry -> entry.getRecipientEmail().equals(email))
            .findFirst().orElseThrow();
        Matcher matcher = Pattern.compile("/reset-password\\?token=([A-Za-z0-9_-]+)").matcher(resetEmail.getBodyText());
        assertThat(matcher.find()).isTrue();
        String token = matcher.group(1);
        assertThat(passwordResetTokenRepository.findAll()).hasSize(1);
        assertThat(passwordResetTokenRepository.findAll().get(0).getTokenHash()).doesNotContain(token);

        mockMvc.perform(post("/api/auth/password-reset/complete")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"token":"%s","newPassword":"ResetPassword123!"}
                    """.formatted(token)))
            .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/account").header("Authorization", "Bearer " + auth.token()))
            .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/password-reset/complete")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"token":"%s","newPassword":"AnotherPassword123!"}
                    """.formatted(token)))
            .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"email":"%s","password":"ResetPassword123!"}
                    """.formatted(email)))
            .andExpect(status().isOk());
    }

    private AuthResponseDTO register(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new RegisterRequestDTO(email, "Password123!"))))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readValue(result.getResponse().getContentAsString(), AuthResponseDTO.class);
    }
}
