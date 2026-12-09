package com.donga.qlhotro;

import com.donga.qlhotro.dto.SupportRequestCreateDTO;
import com.donga.qlhotro.dto.SupportRequestResponseDTO;
import com.donga.qlhotro.dto.SupportRequestUpdateDTO;
import com.donga.qlhotro.entity.*;
import com.donga.qlhotro.enums.Priority;
import com.donga.qlhotro.enums.RequestStatus;
import com.donga.qlhotro.enums.RoleName;
import com.donga.qlhotro.exception.InvalidStatusTransitionException;
import com.donga.qlhotro.repository.*;
import com.donga.qlhotro.service.NotificationService;
import com.donga.qlhotro.service.impl.SupportRequestServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SupportRequestSecurityServiceTest {

    @Mock private SupportRequestRepository supportRequestRepository;
    @Mock private UserRepository userRepository;
    @Mock private CategoryRepository categoryRepository;
    @Mock private RoomRepository roomRepository;
    @Mock private DeviceRepository deviceRepository;
    @Mock private RequestAssignmentRepository requestAssignmentRepository;
    @Mock private RequestHistoryRepository requestHistoryRepository;
    @Mock private NotificationService notificationService;
    @Mock private SlaConfigRepository slaConfigRepository;

    @InjectMocks
    private SupportRequestServiceImpl service;

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    private void mockAuth(String username, String role) {
        var auth = new UsernamePasswordAuthenticationToken(
                username, "pwd", List.of(new SimpleGrantedAuthority(role)));
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    private User makeUser(Long id, String username, RoleName roleName) {
        User u = new User();
        u.setId(id);
        u.setUsername(username);
        u.setFullName(username);
        u.setRoles(Set.of(new Role(roleName, roleName.name())));
        return u;
    }

    @Test
    void createRequest_generatesDatePrefixedCode_andSavesHistory() {
        User student = makeUser(10L, "sv001", RoleName.ROLE_STUDENT);
        Category cat = new Category();
        cat.setId(1L);
        cat.setName("Mạng");

        mockAuth("sv001", "ROLE_STUDENT");
        when(userRepository.findByUsername("sv001")).thenReturn(Optional.of(student));
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(cat));
        when(supportRequestRepository.findByRequestCode(any())).thenReturn(Optional.empty());
        when(supportRequestRepository.save(any())).thenAnswer(inv -> {
            SupportRequest r = inv.getArgument(0);
            r.setId(100L);
            return r;
        });

        SupportRequestCreateDTO dto = new SupportRequestCreateDTO();
        dto.setTitle("Mất kết nối WiFi");
        dto.setDescription("Phòng A201 mất mạng");
        dto.setCategoryId(1L);
        dto.setPriority(Priority.HIGH);

        SupportRequestResponseDTO res = service.createRequest(dto);
        assertNotNull(res.getRequestCode());
        assertTrue(res.getRequestCode().startsWith("REQ-"));
        assertEquals(RequestStatus.PENDING, res.getStatus());
        verify(requestHistoryRepository).save(any(RequestHistory.class));
    }

    @Test
    void oldTechnician_deniedAfterReassignment() {
        User tech1 = makeUser(2L, "kt001", RoleName.ROLE_TECHNICIAN);
        User tech2 = makeUser(3L, "kt002", RoleName.ROLE_TECHNICIAN);
        SupportRequest req = new SupportRequest();
        req.setId(50L);
        req.setStatus(RequestStatus.ASSIGNED);

        RequestAssignment latestForTech2 = new RequestAssignment();
        latestForTech2.setId(200L);
        latestForTech2.setRequest(req);
        latestForTech2.setTechnician(tech2);

        mockAuth("kt001", "ROLE_TECHNICIAN");
        when(userRepository.findByUsername("kt001")).thenReturn(Optional.of(tech1));
        when(supportRequestRepository.findById(50L)).thenReturn(Optional.of(req));
        when(requestAssignmentRepository.findTopByRequestIdOrderByIdDesc(50L)).thenReturn(Optional.of(latestForTech2));

        assertThrows(AccessDeniedException.class, () -> service.acceptRequest(50L, 2L));
        assertThrows(AccessDeniedException.class, () -> service.getRequestById(50L));
    }

    @Test
    void technician_cannotUpdateOrCancelStudentRequest() {
        User student = makeUser(10L, "sv001", RoleName.ROLE_STUDENT);
        User tech = makeUser(2L, "kt001", RoleName.ROLE_TECHNICIAN);
        SupportRequest req = new SupportRequest();
        req.setId(50L);
        req.setStatus(RequestStatus.PENDING);
        req.setRequester(student);

        mockAuth("kt001", "ROLE_TECHNICIAN");
        when(userRepository.findByUsername("kt001")).thenReturn(Optional.of(tech));
        when(supportRequestRepository.findById(50L)).thenReturn(Optional.of(req));

        SupportRequestUpdateDTO updateDTO = new SupportRequestUpdateDTO();
        updateDTO.setTitle("Hacked");
        assertThrows(AccessDeniedException.class, () -> service.updateRequest(50L, updateDTO));
        assertThrows(AccessDeniedException.class, () -> service.cancelRequest(50L, 2L, "Test"));
    }

    @Test
    void invalidTransition_pendingToCompleted_throwsException() {
        User tech = makeUser(2L, "kt001", RoleName.ROLE_TECHNICIAN);
        SupportRequest req = new SupportRequest();
        req.setId(50L);
        req.setStatus(RequestStatus.PENDING);

        RequestAssignment a = new RequestAssignment();
        a.setId(10L);
        a.setRequest(req);
        a.setTechnician(tech);

        mockAuth("kt001", "ROLE_TECHNICIAN");
        when(userRepository.findByUsername("kt001")).thenReturn(Optional.of(tech));
        when(supportRequestRepository.findById(50L)).thenReturn(Optional.of(req));
        when(requestAssignmentRepository.findTopByRequestIdOrderByIdDesc(50L)).thenReturn(Optional.of(a));

        assertThrows(InvalidStatusTransitionException.class, () -> service.completeRequest(50L, 2L, "Done"));
    }
}
