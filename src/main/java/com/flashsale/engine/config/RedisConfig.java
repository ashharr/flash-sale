package com.flashsale.engine.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.script.DefaultRedisScript;

@Configuration
public class RedisConfig {
    @Bean
    public DefaultRedisScript<Long> decrementLuaScript() {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        // The script executes atomically, verifying stock > 0 and decrementing in one O(1) operation[cite: 1]
        script.setScriptText("if (redis.call('get', KEYS[1]) >= ARGV[1]) then return redis.call('decrby', KEYS[1], ARGV[1]) else return -1 end");
        script.setResultType(Long.class);
        return script;
    }
}
