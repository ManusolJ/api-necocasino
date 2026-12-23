package com.necocasino.idempotency;

import org.springframework.stereotype.Service;

import org.springframework.scheduling.annotation.Scheduled;

import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/** Makes a write happen once per key, however many times the browser sends it. */
@Service
public class IdempotencyService {

    private final JsonMapper jsonMapper;
    private final IdempotencyRepository idempotencyRepository;

    public IdempotencyService(JsonMapper jsonMapper, IdempotencyRepository idempotencyRepository) {
        this.jsonMapper = jsonMapper;
        this.idempotencyRepository = idempotencyRepository;
    }

    /**
     * Runs the write and keeps its response, or returns the one kept for this key. The caller's transaction must already
     * hold the player's lock, so two attempts with the same key never run side by side.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public <T> T once(String userId, UUID key, String request, Class<T> responseType, Supplier<T> write) {
        Optional<StoredResponse> stored = idempotencyRepository.find(userId, key);

        if (stored.isPresent()) {
            return replay(stored.get(), request, responseType);
        }

        T response = write.get();
        idempotencyRepository.save(userId, key, new StoredResponse(request, jsonMapper.writeValueAsString(response)));

        return response;
    }

    @Scheduled(cron = "0 0 * * * *")
    public void prune() {
        idempotencyRepository.pruneOlderThanADay();
    }

    private <T> T replay(StoredResponse stored, String request, Class<T> responseType) {
        if (!stored.request().equals(request)) {
            throw new ApiException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }

        return jsonMapper.readValue(stored.response(), responseType);
    }
}
