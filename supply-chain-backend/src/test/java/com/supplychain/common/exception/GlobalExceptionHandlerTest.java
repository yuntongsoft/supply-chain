package com.supplychain.common.exception;

import cn.dev33.satoken.exception.NotPermissionException;
import cn.dev33.satoken.exception.SaTokenException;
import com.supplychain.common.dto.Result;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.nio.charset.StandardCharsets;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 全局异常处理器的状态码与文案约定
 */
class GlobalExceptionHandlerTest {

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new ProbeController())
            .setControllerAdvice(new GlobalExceptionHandler())
            .defaultResponseCharacterEncoding(StandardCharsets.UTF_8)
            .build();

    @Test
    void businessExceptionShouldStayHttp200WithBodyCode() throws Exception {
        mockMvc.perform(get("/probe/business"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.errorCode").value("PARAM_INVALID"))
                .andExpect(jsonPath("$.msg").value("参数不合法"));
    }

    @Test
    void typeMismatchShouldStayHttp200WithBodyCode() throws Exception {
        mockMvc.perform(get("/probe/type/abc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.msg").value("参数格式错误: id"));
    }

    @Test
    void unknownPathShouldReturn404() throws Exception {
        mockMvc.perform(get("/probe/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.msg").value("接口不存在"));
    }

    @Test
    void wrongMethodShouldReturn405() throws Exception {
        mockMvc.perform(get("/probe/json"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value(405));
    }

    @Test
    void unsupportedMediaTypeShouldReturn415() throws Exception {
        mockMvc.perform(post("/probe/json")
                        .contentType("text/plain")
                        .content("plain"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value(415));
    }

    @Test
    void unexpectedExceptionShouldReturnReal500() throws Exception {
        mockMvc.perform(get("/probe/runtime"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(500));
    }

    @Test
    void permissionExceptionShouldReturn403WithoutPermissionCode() throws Exception {
        mockMvc.perform(get("/probe/not-permission"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.msg").value("无权限执行该操作"));
    }

    @Test
    void saTokenExceptionShouldNotEchoInternalMessage() throws Exception {
        mockMvc.perform(get("/probe/sa-token"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.msg").value("无权限执行该操作"));
    }

    @RestController
    @RequestMapping("/probe")
    static class ProbeController {

        @GetMapping("/business")
        Result<Void> business() {
            throw new BusinessException("PARAM_INVALID", "参数不合法");
        }

        @GetMapping("/runtime")
        Result<Void> runtime() {
            throw new IllegalStateException("boom");
        }

        @GetMapping("/not-permission")
        Result<Void> notPermission() {
            throw new NotPermissionException("wms:inbound:save", "admin");
        }

        @GetMapping("/sa-token")
        Result<Void> saToken() {
            throw new SaTokenException("内部权限结构");
        }

        @GetMapping("/not-found")
        Result<Void> notFound() throws NoResourceFoundException {
            throw new NoResourceFoundException(HttpMethod.GET, "missing");
        }

        @GetMapping("/type/{id}")
        Result<Void> type(@PathVariable Long id) {
            return Result.success();
        }

        @PostMapping(value = "/json", consumes = "application/json")
        Result<Void> json(@RequestBody Object body) {
            return Result.success();
        }
    }
}
