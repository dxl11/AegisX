package com.aegisx.examples.controller;

import com.aegisx.examples.service.UserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 用户控制器示例
 * 演示HTTP接口的限流和熔断
 */
@RestController
@RequestMapping("/api/users")
public class UserController {
    
    @Autowired
    private UserService userService;
    
    /**
     * 获取用户信息
     */
    @GetMapping("/{userId}")
    public ResponseEntity<Map<String, Object>> getUserInfo(@PathVariable Long userId) {
        Map<String, Object> user = userService.getUserInfo(userId);
        return ResponseEntity.ok(user);
    }
    
    /**
     * 创建用户
     */
    @PostMapping
    public ResponseEntity<Map<String, Object>> createUser(
            @RequestParam String name,
            @RequestParam String email) {
        Map<String, Object> user = userService.createUser(name, email);
        return ResponseEntity.ok(user);
    }
    
    /**
     * 批量查询用户
     */
    @GetMapping("/batch")
    public ResponseEntity<Map<String, Object>> batchQueryUsers(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        Map<String, Object> result = userService.batchQueryUsers(page, size);
        return ResponseEntity.ok(result);
    }
}
