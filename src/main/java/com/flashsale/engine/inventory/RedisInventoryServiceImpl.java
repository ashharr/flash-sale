package com.flashsale.engine.inventory;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;
import java.util.Collections;

@Service
public class RedisInventoryServiceImpl implements InventoryService {

    private final StringRedisTemplate redisTemplate;
    private final RedisScript<Long> decrementLuaScript;

    public RedisInventoryServiceImpl(StringRedisTemplate redisTemplate, RedisScript<Long> decrementLuaScript) {
        this.redisTemplate = redisTemplate;
        this.decrementLuaScript = decrementLuaScript;
    }

    @Override
    public boolean decrementStock(String saleId, String productId, int quantity) {
        String key = String.format("flashsale:%s:product:%s:stock", saleId, productId); // Redis key format[cite: 1]

        Long result = redisTemplate.execute(
                decrementLuaScript,
                Collections.singletonList(key),
                String.valueOf(quantity)
        );

        return result != null && result >= 0;
    }

    @Override
    public void rollbackStock(String saleId, String productId, int quantity) {
        String key = String.format("flashsale:%s:product:%s:stock", saleId, productId);
        redisTemplate.opsForValue().increment(key, quantity);
    }

    @Override
    public Long getStock(String saleId, String productId) {
        String key = String.format("flashsale:%s:product:%s:stock", saleId, productId);
        String value = redisTemplate.opsForValue().get(key);
        return value == null ? null : Long.parseLong(value);
    }
}
