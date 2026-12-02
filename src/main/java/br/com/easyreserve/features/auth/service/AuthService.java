package br.com.easyreserve.features.auth.service;

import br.com.easyreserve.features.auth.dto.*;

public interface AuthService {
    RegisterResponseDto register(RegisterRequestDto request);
    LoginResponseDto login(LoginRequestDto request);
    AuthMessageResponseDto forgotPassword(ForgotPasswordRequestDto request);
    AuthMessageResponseDto resetPassword(ResetPasswordRequestDto request);
}
