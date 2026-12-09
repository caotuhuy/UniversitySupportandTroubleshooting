package com.donga.qlhotro;

import com.donga.qlhotro.api.RequestAttachmentApiController;
import com.donga.qlhotro.entity.RequestAttachment;
import com.donga.qlhotro.entity.Role;
import com.donga.qlhotro.entity.SupportRequest;
import com.donga.qlhotro.entity.User;
import com.donga.qlhotro.enums.RoleName;
import com.donga.qlhotro.exception.GlobalExceptionHandler;
import com.donga.qlhotro.repository.RequestAssignmentRepository;
import com.donga.qlhotro.repository.SupportRequestRepository;
import com.donga.qlhotro.repository.UserRepository;
import com.donga.qlhotro.service.RequestAttachmentService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class SecurityAndControllerUnitTest {

    @Mock private RequestAttachmentService attachmentService;
    @Mock private UserRepository userRepository;
    @Mock private SupportRequestRepository supportRequestRepository;
    @Mock private RequestAssignmentRepository requestAssignmentRepository;

    @InjectMocks
    private RequestAttachmentApiController attachmentController;

    @AfterEach
    void cleanup() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void attachmentIdor_crossRequestDownloadReturns404() throws Exception {
        User student = new User();
        student.setId(10L);
        student.setUsername("sv001");
        student.setRoles(Set.of(new Role(RoleName.ROLE_STUDENT, "Student")));

        SupportRequest req1 = new SupportRequest();
        req1.setId(1L);
        req1.setRequester(student);

        SupportRequest req2 = new SupportRequest();
        req2.setId(2L);

        RequestAttachment attFromReq2 = new RequestAttachment();
        attFromReq2.setId(999L);
        attFromReq2.setRequest(req2);

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("sv001", "pwd",
                        List.of(new SimpleGrantedAuthority("ROLE_STUDENT"))));

        when(userRepository.findByUsername("sv001")).thenReturn(Optional.of(student));
        when(supportRequestRepository.findById(1L)).thenReturn(Optional.of(req1));
        when(attachmentService.getAttachmentEntity(999L)).thenReturn(attFromReq2);

        MockMvc mvc = MockMvcBuilders.standaloneSetup(attachmentController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mvc.perform(get("/api/requests/1/attachments/999/download"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));

        mvc.perform(delete("/api/requests/1/attachments/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void globalExceptionHandler_handlesDataIntegrityAs409WithoutSqlLeak() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        var resp = handler.handleDataIntegrityViolation(
                new DataIntegrityViolationException("could not execute statement; SQL [delete from users]"));
        assertEquals(409, resp.getStatusCode().value());
        assertFalse(resp.getBody().getMessage().contains("SQL"));
    }
}
