package com.example.shirodemo.config;

import org.apache.shiro.codec.Base64;
import org.apache.shiro.mgt.SecurityManager;
import org.apache.shiro.realm.text.IniRealm;
import org.apache.shiro.spring.web.ShiroFilterFactoryBean;
import org.apache.shiro.web.mgt.CookieRememberMeManager;
import org.apache.shiro.web.mgt.DefaultWebSecurityManager;
import org.apache.shiro.web.servlet.Cookie;
import org.apache.shiro.web.servlet.SimpleCookie;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Shiro 配置类
 * 
 * ⚠️ 警告：此配置包含故意设计的安全漏洞（CVE-2016-4437）
 * 仅用于安全学习和漏洞复现研究目的
 * 
 * 漏洞点：
 * 1. 使用了存在漏洞的 Shiro 版本 1.2.4
 * 2. 硬编码了默认密钥 kPH+bIxk5D2deZiIxcaaaA==
 * 3. 启用了 RememberMe 功能
 */
@Configuration
public class ShiroConfig {

    /**
     * CVE-2016-4437 默认密钥
     * 该密钥是 Shiro 1.2.4 及之前版本的硬编码默认密钥
     * 攻击者可以使用此密钥伪造 RememberMe Cookie，执行反序列化攻击
     */
    private static final String VULNERABLE_CIPHER_KEY = "kPH+bIxk5D2deZiIxcaaaA==";

    @Bean
    public IniRealm iniRealm() {
        return new IniRealm("classpath:shiro-users.ini");
    }

    /**
     * RememberMe Cookie 配置
     * name必须是 rememberMe 才能触发 rememberMeManager
     */
    @Bean
    public Cookie rememberMeCookie() {
        SimpleCookie cookie = new SimpleCookie("rememberMe");
        cookie.setHttpOnly(true);
        // Cookie有效期7天
        cookie.setMaxAge(7 * 24 * 60 * 60);
        cookie.setPath("/");
        return cookie;
    }

    /**
     * RememberMeManager 配置 - 漏洞核心
     * 
     * ⚠️ 漏洞说明：
     * Shiro 1.2.4 及之前的版本使用默认的 AES 加密密钥
     * 该密钥是硬编码的，且可以被公开获取
     * 
     * 攻击步骤：
     * 1. 使用 ysoserial 生成恶意反序列化 payload
     * 2. 使用默认密钥 AES 加密 payload
     * 3. Base64 编码加密后的内容
     * 4. 将编码后的内容作为 rememberMe Cookie 发送
     * 5. 服务器解密并反序列化，触发 RCE
     */
    @Bean
    public CookieRememberMeManager rememberMeManager(Cookie rememberMeCookie) {
        CookieRememberMeManager manager = new CookieRememberMeManager();
        manager.setCookie(rememberMeCookie);
        
        // ⚠️ 漏洞配置：使用硬编码的默认密钥
        // 这是 CVE-2016-4437 的核心漏洞点
        // 正确的做法应该是生成随机密钥： KeyGenerator.getInstance("AES").generateKey()
        byte[] cipherKey = Base64.decode(VULNERABLE_CIPHER_KEY);
        manager.setCipherKey(cipherKey);
        
        return manager;
    }

    @Bean
    public SecurityManager securityManager(IniRealm iniRealm, CookieRememberMeManager rememberMeManager) {
        DefaultWebSecurityManager securityManager = new DefaultWebSecurityManager();
        securityManager.setRealm(iniRealm);
        // 设置 RememberMeManager，启用记住我功能
        securityManager.setRememberMeManager(rememberMeManager);
        return securityManager;
    }

    @Bean
    public ShiroFilterFactoryBean shiroFilterFactoryBean(SecurityManager securityManager) {
        ShiroFilterFactoryBean bean = new ShiroFilterFactoryBean();
        bean.setSecurityManager(securityManager);
        bean.setLoginUrl("/login");
        bean.setSuccessUrl("/");
        bean.setUnauthorizedUrl("/unauthorized");

        Map<String, String> filterMap = new LinkedHashMap<>();
        filterMap.put("/login", "anon");
        filterMap.put("/doLogin", "anon");
        filterMap.put("/logout", "logout");
        filterMap.put("/css/**", "anon");
        filterMap.put("/public", "anon");
        // admin 页面需要认证，但 rememberMe 用户也可以访问
        filterMap.put("/admin", "authc");
        // user 过滤器：允许已认证或使用 rememberMe 的用户访问
        filterMap.put("/**", "user");
        bean.setFilterChainDefinitionMap(filterMap);
        return bean;
    }
}
