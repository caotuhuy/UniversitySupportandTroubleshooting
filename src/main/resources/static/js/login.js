// JavaScript cho trang Login
document.addEventListener('DOMContentLoaded', () => {
    const passwordInput = document.getElementById('password');
    const toggleBtn = document.getElementById('togglePasswordBtn');
    const eyeOpen = document.getElementById('eyeOpen');
    const eyeClosed = document.getElementById('eyeClosed');

    if (toggleBtn && passwordInput) {
        toggleBtn.addEventListener('click', () => {
            const isText = passwordInput.type === 'text';
            passwordInput.type = isText ? 'password' : 'text';
            if (eyeOpen && eyeClosed) {
                eyeOpen.style.display = isText ? '' : 'none';
                eyeClosed.style.display = isText ? 'none' : '';
            }
            toggleBtn.setAttribute('aria-label', isText ? 'Hiện mật khẩu' : 'Ẩn mật khẩu');
        });
    }

    const loginForm = document.getElementById('loginForm');
    const submitBtn = document.getElementById('btnSubmitLogin');
    if (loginForm && submitBtn) {
        loginForm.addEventListener('submit', () => {
            submitBtn.classList.add('btn-loading');
            submitBtn.disabled = true;
        });
    }
});

// Tiện ích click để tự động điền tài khoản mẫu
window.fillLogin = (username, password) => {
    const uInput = document.getElementById('username');
    const pInput = document.getElementById('password');
    if (uInput && pInput) {
        uInput.value = username;
        pInput.value = password;
        uInput.focus();
    }
};
