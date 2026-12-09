package com.donga.qlhotro.service.impl;

import com.donga.qlhotro.dto.RoleResponseDTO;
import com.donga.qlhotro.dto.UserRequestDTO;
import com.donga.qlhotro.dto.UserResponseDTO;
import com.donga.qlhotro.entity.Role;
import com.donga.qlhotro.entity.User;
import com.donga.qlhotro.enums.UserStatus;
import com.donga.qlhotro.exception.ResourceNotFoundException;
import com.donga.qlhotro.repository.RoleRepository;
import com.donga.qlhotro.repository.UserRepository;
import com.donga.qlhotro.service.UserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    public UserServiceImpl(UserRepository userRepository,
                           RoleRepository roleRepository,
                           org.springframework.security.crypto.password.PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional(readOnly = true)
    public List<UserResponseDTO> getAllUsers() {
        return userRepository.findAll().stream()
                .map(this::mapToResponseDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public UserResponseDTO getUserById(Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Người dùng", "id", id));
        return mapToResponseDTO(user);
    }

    @Override
    @Transactional(readOnly = true)
    public UserResponseDTO getUserByUsername(String username) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("Người dùng", "username", username));
        return mapToResponseDTO(user);
    }

    @Override
    @Transactional
    public UserResponseDTO createUser(UserRequestDTO request) {
        if (userRepository.existsByUsername(request.getUsername())) {
            throw new IllegalArgumentException("Tên đăng nhập đã tồn tại: " + request.getUsername());
        }
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new IllegalArgumentException("Email đã tồn tại: " + request.getEmail());
        }

        User user = new User();
        user.setUsername(request.getUsername());
        String rawPassword = (request.getPassword() != null && !request.getPassword().isBlank()) 
                ? request.getPassword() : "123456";
        user.setPassword(passwordEncoder.encode(rawPassword));
        user.setFullName(request.getFullName());
        user.setEmail(request.getEmail());
        user.setPhone(request.getPhone());
        user.setStudentCode(request.getStudentCode());
        user.setEmployeeCode(request.getEmployeeCode());
        user.setStatus(request.getStatus() != null ? request.getStatus() : UserStatus.ACTIVE);

        if (request.getRoleIds() != null && !request.getRoleIds().isEmpty()) {
            Set<Role> roles = new HashSet<>(roleRepository.findAllById(request.getRoleIds()));
            user.setRoles(roles);
        }

        User saved = userRepository.save(user);
        return mapToResponseDTO(saved);
    }

    @Override
    @Transactional
    public UserResponseDTO updateUser(Long id, UserRequestDTO request) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Người dùng", "id", id));

        user.setFullName(request.getFullName());
        user.setPhone(request.getPhone());
        user.setStudentCode(request.getStudentCode());
        user.setEmployeeCode(request.getEmployeeCode());
        if (request.getStatus() != null) {
            user.setStatus(request.getStatus());
        }

        if (request.getPassword() != null && !request.getPassword().isBlank()) {
            user.setPassword(passwordEncoder.encode(request.getPassword()));
        }

        if (request.getRoleIds() != null) {
            Set<Role> roles = new HashSet<>(roleRepository.findAllById(request.getRoleIds()));
            boolean wasAdmin = user.getRoles().stream()
                    .anyMatch(r -> r.getName() == com.donga.qlhotro.enums.RoleName.ROLE_ADMIN);
            boolean willBeAdmin = roles.stream()
                    .anyMatch(r -> r.getName() == com.donga.qlhotro.enums.RoleName.ROLE_ADMIN);
            if (wasAdmin && !willBeAdmin) {
                ensureNotLastActiveAdmin(id);
            }
            user.setRoles(roles);
        }

        if (request.getStatus() == UserStatus.LOCKED || request.getStatus() == UserStatus.INACTIVE) {
            boolean isAdmin = user.getRoles().stream()
                    .anyMatch(r -> r.getName() == com.donga.qlhotro.enums.RoleName.ROLE_ADMIN);
            if (isAdmin) {
                ensureNotLastActiveAdmin(id);
            }
        }

        User updated = userRepository.save(user);
        return mapToResponseDTO(updated);
    }

    @Override
    @Transactional
    public void deleteUser(Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Người dùng", "id", id));
        boolean isAdmin = user.getRoles().stream()
                .anyMatch(r -> r.getName() == com.donga.qlhotro.enums.RoleName.ROLE_ADMIN);
        if (isAdmin) {
            ensureNotLastActiveAdmin(id);
        }
        userRepository.delete(user);
    }

    @Override
    @Transactional
    public UserResponseDTO lockUser(Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Người dùng", "id", id));
        boolean isAdmin = user.getRoles().stream()
                .anyMatch(r -> r.getName() == com.donga.qlhotro.enums.RoleName.ROLE_ADMIN);
        if (isAdmin) {
            ensureNotLastActiveAdmin(id);
        }
        user.setStatus(UserStatus.LOCKED);
        return mapToResponseDTO(userRepository.save(user));
    }

    private void ensureNotLastActiveAdmin(Long targetUserId) {
        long otherActiveAdmins = userRepository.findAll().stream()
                .filter(u -> !u.getId().equals(targetUserId))
                .filter(u -> u.getStatus() == UserStatus.ACTIVE)
                .filter(u -> u.getRoles() != null && u.getRoles().stream()
                        .anyMatch(r -> r.getName() == com.donga.qlhotro.enums.RoleName.ROLE_ADMIN))
                .count();
        if (otherActiveAdmins == 0) {
            throw new IllegalArgumentException("Không thể khóa, xóa hoặc thu hồi quyền của Quản trị viên hoạt động cuối cùng.");
        }
    }

    @Override
    @Transactional
    public UserResponseDTO unlockUser(Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Người dùng", "id", id));
        user.setStatus(UserStatus.ACTIVE);
        return mapToResponseDTO(userRepository.save(user));
    }

    private UserResponseDTO mapToResponseDTO(User user) {
        UserResponseDTO dto = new UserResponseDTO();
        dto.setId(user.getId());
        dto.setUsername(user.getUsername());
        dto.setFullName(user.getFullName());
        dto.setEmail(user.getEmail());
        dto.setPhone(user.getPhone());
        dto.setStudentCode(user.getStudentCode());
        dto.setEmployeeCode(user.getEmployeeCode());
        dto.setStatus(user.getStatus());
        dto.setCreatedAt(user.getCreatedAt());
        dto.setUpdatedAt(user.getUpdatedAt());

        if (user.getRoles() != null) {
            Set<RoleResponseDTO> roleDTOs = user.getRoles().stream()
                    .map(role -> new RoleResponseDTO(role.getId(), role.getName(), role.getDescription()))
                    .collect(Collectors.toSet());
            dto.setRoles(roleDTOs);
        }
        return dto;
    }
}
