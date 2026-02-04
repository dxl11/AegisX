package com.aegisx.sdk.aspect;

import com.aegisx.common.CircuitBreakerRule;
import com.aegisx.common.LimitAlgorithm;
import com.aegisx.common.RateLimitRule;
import com.aegisx.common.RuleDimension;
import com.aegisx.dataplane.RateLimitExecutor;
import com.aegisx.sdk.annotation.CircuitBreaker;
import com.aegisx.sdk.annotation.Fallback;
import com.aegisx.sdk.annotation.RateLimit;
import com.aegisx.sdk.exception.CircuitBreakerOpenException;
import com.aegisx.sdk.exception.RateLimitException;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;

/**
 * 限流和熔断AOP切面
 * 
 * 执行流程：
 * 1. AOP拦截方法调用
 * 2. 限流检查
 * 3. 熔断检查
 * 4. 执行业务方法
 * 5. 记录结果（成功/失败、响应时间）
 */
@Aspect
@Component
public class RateLimitAspect {
    
    private static final Logger logger = LoggerFactory.getLogger(RateLimitAspect.class);
    
    @Autowired(required = false)
    private RateLimitExecutor rateLimitExecutor;
    
    @Around("@annotation(com.aegisx.sdk.annotation.RateLimit) || " +
            "@annotation(com.aegisx.sdk.annotation.CircuitBreaker)")
    public Object around(ProceedingJoinPoint joinPoint) throws Throwable {
        if (rateLimitExecutor == null) {
            // 未配置执行器，直接执行
            return joinPoint.proceed();
        }
        
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Method method = signature.getMethod();
        String resource = getResourceName(method, joinPoint);
        
        long startTime = System.nanoTime();
        
        try {
            // 1. 限流检查
            RateLimit rateLimitAnnotation = method.getAnnotation(RateLimit.class);
            if (rateLimitAnnotation != null) {
                RateLimitRule rule = buildRateLimitRule(rateLimitAnnotation, resource);
                RateLimitExecutor.RateLimitResult result = rateLimitExecutor.execute(
                        resource, 
                        rateLimitAnnotation.dimension(), 
                        null // 维度值可以从上下文获取
                );
                
                if (!result.isAllowed()) {
                    throw new RateLimitException(result.getReason());
                }
            }
            
            // 2. 熔断检查（在限流检查之后）
            CircuitBreaker circuitBreakerAnnotation = method.getAnnotation(CircuitBreaker.class);
            if (circuitBreakerAnnotation != null) {
                // 熔断检查在RateLimitExecutor中已处理
            }
            
            // 3. 执行业务方法
            Object result = joinPoint.proceed();
            
            // 4. 记录成功
            long responseTime = System.nanoTime() - startTime;
            rateLimitExecutor.recordSuccess(resource, responseTime);
            
            return result;
            
        } catch (RateLimitException | CircuitBreakerOpenException e) {
            // 限流或熔断异常，尝试降级
            long responseTime = System.nanoTime() - startTime;
            rateLimitExecutor.recordFailure(resource, responseTime);
            
            Fallback fallbackAnnotation = method.getAnnotation(Fallback.class);
            if (fallbackAnnotation != null) {
                return handleFallback(joinPoint, fallbackAnnotation, e);
            }
            
            throw e;
            
        } catch (Throwable e) {
            // 业务异常，记录失败
            long responseTime = System.nanoTime() - startTime;
            rateLimitExecutor.recordFailure(resource, responseTime);
            throw e;
        }
    }
    
    /**
     * 构建限流规则
     */
    private RateLimitRule buildRateLimitRule(RateLimit annotation, String resource) {
        RateLimitRule rule = new RateLimitRule();
        rule.setRuleId("annotation_" + resource);
        rule.setResource(resource);
        rule.setAlgorithm(annotation.algorithm());
        rule.setQps(annotation.qps());
        rule.setDimension(annotation.dimension());
        rule.setDistributed(annotation.distributed());
        rule.setTimeWindow(annotation.timeWindow());
        rule.setTokenBucketCapacity(annotation.tokenBucketCapacity());
        rule.setTokenBucketRefillRate(annotation.tokenBucketRefillRate());
        rule.setErrorMessage(annotation.errorMessage());
        rule.setEnabled(true);
        return rule;
    }
    
    /**
     * 获取资源名称
     */
    private String getResourceName(Method method, ProceedingJoinPoint joinPoint) {
        RateLimit rateLimitAnnotation = method.getAnnotation(RateLimit.class);
        if (rateLimitAnnotation != null && !rateLimitAnnotation.resource().isEmpty()) {
            return rateLimitAnnotation.resource();
        }
        
        CircuitBreaker circuitBreakerAnnotation = method.getAnnotation(CircuitBreaker.class);
        if (circuitBreakerAnnotation != null && !circuitBreakerAnnotation.resource().isEmpty()) {
            return circuitBreakerAnnotation.resource();
        }
        
        // 默认使用类名+方法名
        return joinPoint.getTarget().getClass().getName() + "." + method.getName();
    }
    
    /**
     * 处理降级
     */
    private Object handleFallback(ProceedingJoinPoint joinPoint, Fallback fallback, Throwable cause) throws Throwable {
        try {
            MethodSignature signature = (MethodSignature) joinPoint.getSignature();
            Method method = signature.getMethod();
            Class<?> targetClass = joinPoint.getTarget().getClass();
            
            // 查找降级方法
            Method fallbackMethod = findFallbackMethod(targetClass, fallback.fallbackMethod(), method);
            if (fallbackMethod != null) {
                fallbackMethod.setAccessible(true);
                return fallbackMethod.invoke(joinPoint.getTarget(), joinPoint.getArgs());
            }
            
            // 如果找不到降级方法，返回默认值
            if (!fallback.defaultValue().isEmpty()) {
                // 简化实现：返回默认值字符串
                // 实际应该根据返回类型进行类型转换
                return fallback.defaultValue();
            }
            
        } catch (Exception e) {
            logger.error("Fallback execution failed", e);
        }
        
        throw cause;
    }
    
    /**
     * 查找降级方法
     */
    private Method findFallbackMethod(Class<?> clazz, String methodName, Method originalMethod) {
        try {
            Method method = clazz.getDeclaredMethod(methodName, originalMethod.getParameterTypes());
            if (method.getReturnType().isAssignableFrom(originalMethod.getReturnType())) {
                return method;
            }
        } catch (NoSuchMethodException e) {
            // 尝试查找同名方法
            for (Method m : clazz.getDeclaredMethods()) {
                if (m.getName().equals(methodName)) {
                    return m;
                }
            }
        }
        return null;
    }
}
