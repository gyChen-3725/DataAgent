package cn.cgy.data.agent.auth.controller;

import cn.cgy.data.agent.auth.dto.LoginRequest;
import cn.cgy.data.agent.auth.dto.LoginUserVO;
import cn.cgy.data.agent.auth.service.AuthService;
import cn.cgy.data.agent.auth.service.LoginRateLimiter;
import cn.cgy.data.agent.common.R;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证接口（登录、登出、当前用户）。
 *
 * 不需要登录即可访问 /auth/login，其他接口需要登录（由 SaTokenConfig 拦截器控制）。
 */
@Slf4j
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final LoginRateLimiter loginRateLimiter;

    /**
     * 登录。
     */
    @PostMapping("/login")
    public R<LoginUserVO> login(@RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        String username = request == null ? null : request.getUsername();
        loginRateLimiter.check(httpRequest, username);
        LoginUserVO user;
        try {
            user = authService.login(request);
        } catch (IllegalArgumentException error) {
            loginRateLimiter.recordFailure(httpRequest, username);
            throw error;
        }
        loginRateLimiter.clearAccountFailures(httpRequest, username);
        return R.ok("登录成功", user);
    }

    /**
     * 登出。
     */
    @PostMapping("/logout")
    public R<Void> logout() {
        authService.logout();
        return R.ok();
    }

    /**
     * 当前登录用户完整信息（含角色、部门、数据范围）。
     */
    @GetMapping("/me")
    public R<LoginUserVO> me() {
        return R.ok(authService.getCurrentUser());
    }
}
