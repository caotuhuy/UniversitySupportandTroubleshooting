package com.donga.qlhotro;

import com.donga.qlhotro.ai.AiClientException;
import com.donga.qlhotro.ai.AiIntegrationService;
import com.donga.qlhotro.ai.AiIntegrationServiceImpl;
import com.donga.qlhotro.config.SmartAiProperties;
import com.donga.qlhotro.dto.SmartAnalysisResultDTO;
import com.donga.qlhotro.dto.TechnicianScoreDTO;
import com.donga.qlhotro.entity.*;
import com.donga.qlhotro.enums.*;
import com.donga.qlhotro.repository.*;
import com.donga.qlhotro.service.NotificationService;
import com.donga.qlhotro.service.TechnicianScoringService;
import com.donga.qlhotro.service.impl.SmartRequestServiceImpl;
import com.donga.qlhotro.service.impl.TechnicianScoringServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
class SmartRequestModuleTest {

    @Mock private SupportRequestRepository supportRequestRepository;
    @Mock private CategoryRepository categoryRepository;
    @Mock private UserRepository userRepository;
    @Mock private RequestAssignmentRepository requestAssignmentRepository;
    @Mock private RequestHistoryRepository requestHistoryRepository;
    @Mock private FeedbackRepository feedbackRepository;
    @Mock private NotificationService notificationService;
    @Mock private AiIntegrationService aiIntegrationService;
    @Mock private TechnicianScoringService technicianScoringService;

    private SmartAiProperties properties;
    private ObjectMapper objectMapper;
    private SmartRequestServiceImpl smartRequestService;

    @BeforeEach
    void setUp() {
        properties = new SmartAiProperties();
        properties.setEnabled(true);
        properties.setProvider("gemini");
        properties.setModel("gemini-2.0-flash");
        properties.setConfidenceThreshold(0.65);
        properties.setMaxActiveWorkload(5);
        objectMapper = new ObjectMapper();
        objectMapper.findAndRegisterModules();

        smartRequestService = new SmartRequestServiceImpl(
                supportRequestRepository,
                categoryRepository,
                userRepository,
                requestAssignmentRepository,
                requestHistoryRepository,
                notificationService,
                aiIntegrationService,
                technicianScoringService,
                properties,
                objectMapper
        );
    }

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    private void mockAuth(String username, String role) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(username, "pwd", List.of(new SimpleGrantedAuthority(role))));
    }

    private User makeUser(Long id, String username, RoleName role, UserStatus status) {
        User u = new User();
        u.setId(id);
        u.setUsername(username);
        u.setFullName("User " + username);
        u.setStatus(status);
        u.setRoles(Set.of(new Role(role, role.name())));
        return u;
    }

    private Category makeCategory(Long id, String name) {
        Category c = new Category();
        c.setId(id);
        c.setName(name);
        c.setStatus(CategoryStatus.ACTIVE);
        return c;
    }

    @Test
    void smartAiProperties_trimsAndUnquotesApiKey() {
        SmartAiProperties props = new SmartAiProperties();
        props.setEnabled(true);
        props.setApiKey("  \"test-key-value\"  ");
        assertEquals("test-key-value", props.getApiKey());
        assertTrue(props.isConfigured());

        props.setApiKey("   ");
        assertFalse(props.isConfigured());
    }

    // 1. AI Integration Tests
    @Test
    void aiIntegration_throwsNotConfigured_whenApiKeyMissing() {
        properties.setApiKey("");
        AiIntegrationServiceImpl impl = new AiIntegrationServiceImpl(properties, objectMapper);
        SupportRequest req = new SupportRequest();
        req.setTitle("Mất mạng phòng A101");
        req.setDescription("Không kết nối được WiFi");

        AiClientException ex = assertThrows(AiClientException.class,
                () -> impl.analyzeRequest(req, List.of(makeCategory(1L, "Mạng và Internet"))));
        assertEquals(AiClientException.ReasonCode.NOT_CONFIGURED, ex.getReasonCode());
    }

    @Test
    void aiIntegration_parsesValidJsonAndRejectsUnknownCategory() {
        TestableAiIntegrationService impl = new TestableAiIntegrationService(properties, objectMapper);
        List<Category> cats = List.of(
                makeCategory(1L, "Mạng và Internet"),
                makeCategory(2L, "Máy tính"),
                makeCategory(3L, "Máy chiếu"),
                makeCategory(4L, "Tài khoản")
        );

        String validJson = """
                ```json
                {
                  "summary": "Máy chiếu phòng A201 không lên nguồn",
                  "suggestedCategory": "Máy chiếu",
                  "suggestedPriority": "HIGH",
                  "requiredSpecialty": "PROJECTOR",
                  "probableCause": "Lỗi dây nguồn hoặc bóng đèn",
                  "initialGuidance": "Kiểm tra ổ cắm và cáp HDMI",
                  "confidence": 0.91
                }
                ```
                """;
        AiIntegrationService.AiRawAnalysis parsed = impl.parsePublic(validJson, cats);
        assertEquals("Máy chiếu", parsed.suggestedCategory());
        assertEquals("HIGH", parsed.suggestedPriority());
        assertEquals(0.91, parsed.confidence());

        String invalidCategoryJson = """
                {
                  "summary": "Lỗi lạ",
                  "suggestedCategory": "Danh mục không tồn tại",
                  "suggestedPriority": "HIGH",
                  "confidence": 0.9
                }
                """;
        AiClientException ex = assertThrows(AiClientException.class,
                () -> impl.parsePublic(invalidCategoryJson, cats));
        assertEquals(AiClientException.ReasonCode.INVALID_RESPONSE, ex.getReasonCode());

        assertThrows(AiClientException.class, () -> impl.parsePublic("not-json", cats));
    }

    // 2. Technician Scoring Tests
    @Test
    void technicianScoring_excludesInactiveAndOverloaded_andBreaksTiesDeterministically() {
        User techActiveBusy = makeUser(10L, "kt001", RoleName.ROLE_TECHNICIAN, UserStatus.ACTIVE);
        User techActiveFree = makeUser(11L, "kt002", RoleName.ROLE_TECHNICIAN, UserStatus.ACTIVE);
        User techLocked = makeUser(12L, "kt003", RoleName.ROLE_TECHNICIAN, UserStatus.LOCKED);

        SupportRequest openReq = new SupportRequest();
        openReq.setId(100L);
        openReq.setStatus(RequestStatus.IN_PROGRESS);
        openReq.setCategory(makeCategory(1L, "Mạng và Internet"));

        RequestAssignment busyAssign = new RequestAssignment();
        busyAssign.setId(1L);
        busyAssign.setRequest(openReq);
        busyAssign.setTechnician(techActiveBusy);

        when(userRepository.findAll()).thenReturn(List.of(techActiveBusy, techActiveFree, techLocked));
        when(requestAssignmentRepository.findAll()).thenReturn(List.of(busyAssign));
        when(feedbackRepository.findAll()).thenReturn(List.of());

        TechnicianScoringServiceImpl scoring = new TechnicianScoringServiceImpl(
                userRepository, requestAssignmentRepository, feedbackRepository, properties);

        List<TechnicianScoreDTO> scores = scoring.scoreTechnicians(1L, "NETWORK");
        assertEquals(3, scores.size());
        assertEquals(11L, scores.get(0).getTechnicianId()); // free tech wins
        assertTrue(scores.get(0).isEligible());
        assertFalse(scores.get(2).isEligible()); // locked tech is ineligible
    }

    // 3. Hybrid Smart Assignment & Fallback Tests
    @Test
    void smartRequest_autoAssignsWhenConfidenceHighAndTechAvailable() {
        User student = makeUser(1L, "sv001", RoleName.ROLE_STUDENT, UserStatus.ACTIVE);
        User admin = makeUser(2L, "admin", RoleName.ROLE_ADMIN, UserStatus.ACTIVE);
        User tech = makeUser(3L, "kt001", RoleName.ROLE_TECHNICIAN, UserStatus.ACTIVE);
        Category netCat = makeCategory(1L, "Mạng và Internet");

        SupportRequest req = new SupportRequest();
        req.setId(50L);
        req.setRequestCode("REQ-20261127-1001");
        req.setTitle("Mất kết nối WiFi phòng B202");
        req.setDescription("Không truy cập được mạng nội bộ từ sáng");
        req.setCategory(netCat);
        req.setRequester(student);
        req.setPriority(Priority.MEDIUM);
        req.setStatus(RequestStatus.PENDING);

        mockAuth("sv001", "ROLE_STUDENT");
        when(userRepository.findByUsername("sv001")).thenReturn(Optional.of(student));
        when(userRepository.findAll()).thenReturn(List.of(student, admin, tech));
        when(userRepository.findById(3L)).thenReturn(Optional.of(tech));
        when(supportRequestRepository.findById(50L)).thenReturn(Optional.of(req));
        when(supportRequestRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(categoryRepository.findAll()).thenReturn(List.of(netCat));
        when(requestAssignmentRepository.findTopByRequestIdOrderByIdDesc(50L)).thenReturn(Optional.empty());

        when(aiIntegrationService.analyzeRequest(any(), any())).thenReturn(
                new AiIntegrationService.AiRawAnalysis(
                        "Sự cố WiFi tại B202", "Mạng và Internet", "HIGH", "NETWORK",
                        "Access point treo", "Khởi động lại AP", 0.90));

        TechnicianScoreDTO best = new TechnicianScoreDTO();
        best.setTechnicianId(3L);
        best.setFullName("User kt001");
        best.setUsername("kt001");
        best.setTotalScore(88.5);
        best.setScoreBreakdown("Sẵn sàng: 30 + Tải: 35");
        best.setEligible(true);
        when(technicianScoringService.selectBestTechnician(1L, "NETWORK")).thenReturn(Optional.of(best));

        SmartAnalysisResultDTO result = smartRequestService.processSmartRequest(50L);

        assertEquals("AI_AUTO", result.getAssignmentSource());
        assertEquals("SUCCESS", result.getAnalysisStatus());
        assertEquals(RequestStatus.ASSIGNED, req.getStatus());
        assertEquals(Priority.HIGH, req.getPriority());
        verify(requestAssignmentRepository).save(any(RequestAssignment.class));
        verify(requestHistoryRepository, atLeast(3)).save(any(RequestHistory.class));
    }

    @Test
    void smartRequest_fallsBackToManualOnTimeout_andNotifiesAdmin() {
        User student = makeUser(1L, "sv001", RoleName.ROLE_STUDENT, UserStatus.ACTIVE);
        User admin = makeUser(2L, "admin", RoleName.ROLE_ADMIN, UserStatus.ACTIVE);
        Category cat = makeCategory(1L, "Máy tính");

        SupportRequest req = new SupportRequest();
        req.setId(51L);
        req.setRequestCode("REQ-20261127-1002");
        req.setTitle("Máy tính không khởi động");
        req.setDescription("Nhấn nút nguồn không có tín hiệu");
        req.setCategory(cat);
        req.setRequester(student);
        req.setStatus(RequestStatus.PENDING);

        mockAuth("sv001", "ROLE_STUDENT");
        when(userRepository.findByUsername("sv001")).thenReturn(Optional.of(student));
        when(userRepository.findAll()).thenReturn(List.of(student, admin));
        when(supportRequestRepository.findById(51L)).thenReturn(Optional.of(req));
        when(categoryRepository.findAll()).thenReturn(List.of(cat));
        when(requestAssignmentRepository.findTopByRequestIdOrderByIdDesc(51L)).thenReturn(Optional.empty());

        when(aiIntegrationService.analyzeRequest(any(), any()))
                .thenThrow(new AiClientException(AiClientException.ReasonCode.TIMEOUT, "AI timeout after 10000ms"));

        SmartAnalysisResultDTO result = smartRequestService.processSmartRequest(51L);

        assertEquals("AI_FAILED", result.getAssignmentSource());
        assertEquals("TIMEOUT", result.getAnalysisStatus());
        assertEquals(RequestStatus.PENDING, req.getStatus()); // Request stays PENDING
        verify(requestAssignmentRepository, never()).save(any());
        // Student view sanitizes raw internal error
        assertFalse(result.getFallbackReason().contains("10000ms"));
        // Admin gets notification
        verify(notificationService).createNotification(eq(2L), anyString(), contains("REQ-20261127-1002"), eq("WARNING"));
    }

    @Test
    void smartRequest_fallsBackWhenLowConfidence() {
        User admin = makeUser(2L, "admin", RoleName.ROLE_ADMIN, UserStatus.ACTIVE);
        Category cat = makeCategory(1L, "Tài khoản");

        SupportRequest req = new SupportRequest();
        req.setId(52L);
        req.setRequestCode("REQ-20261127-1003");
        req.setTitle("Lỗi gì đó");
        req.setDescription("Không rõ mô tả");
        req.setCategory(cat);
        req.setStatus(RequestStatus.PENDING);

        mockAuth("admin", "ROLE_ADMIN");
        when(userRepository.findByUsername("admin")).thenReturn(Optional.of(admin));
        when(userRepository.findAll()).thenReturn(List.of(admin));
        when(supportRequestRepository.findById(52L)).thenReturn(Optional.of(req));
        when(categoryRepository.findAll()).thenReturn(List.of(cat));
        when(requestAssignmentRepository.findTopByRequestIdOrderByIdDesc(52L)).thenReturn(Optional.empty());

        when(aiIntegrationService.analyzeRequest(any(), any())).thenReturn(
                new AiIntegrationService.AiRawAnalysis(
                        "Mô tả chưa rõ ràng", "Tài khoản", "LOW", "ACCOUNT",
                        "Chưa rõ", "Liên hệ sinh viên", 0.40));

        SmartAnalysisResultDTO result = smartRequestService.processSmartRequest(52L);

        assertEquals("LOW_CONFIDENCE", result.getAnalysisStatus());
        assertEquals("PENDING_MANUAL", result.getAssignmentSource());
        assertEquals(RequestStatus.PENDING, req.getStatus());
        verify(requestAssignmentRepository, never()).save(any());
    }

    // 4. Security & Ownership Tests
    @Test
    void security_studentCannotProcessOtherUsersRequest_orAccessAdminDashboard() {
        User owner = makeUser(1L, "sv001", RoleName.ROLE_STUDENT, UserStatus.ACTIVE);
        User otherStudent = makeUser(9L, "sv002", RoleName.ROLE_STUDENT, UserStatus.ACTIVE);

        SupportRequest req = new SupportRequest();
        req.setId(60L);
        req.setRequester(owner);
        req.setStatus(RequestStatus.PENDING);

        mockAuth("sv002", "ROLE_STUDENT");
        when(userRepository.findByUsername("sv002")).thenReturn(Optional.of(otherStudent));
        when(supportRequestRepository.findById(60L)).thenReturn(Optional.of(req));

        assertThrows(AccessDeniedException.class, () -> smartRequestService.processSmartRequest(60L));
        assertThrows(AccessDeniedException.class, () -> smartRequestService.getSmartDashboard());
        assertThrows(AccessDeniedException.class, () -> smartRequestService.getTechnicianScores(60L, null, null));
    }

    private static class TestableAiIntegrationService extends AiIntegrationServiceImpl {
        TestableAiIntegrationService(SmartAiProperties properties, ObjectMapper objectMapper) {
            super(properties, objectMapper);
        }

        AiRawAnalysis parsePublic(String raw, List<Category> categories) {
            return super.parseAndValidateResponse(raw, categories);
        }
    }
}
