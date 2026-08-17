package com.example.demo.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.options.ChatOptions;
import org.springframework.ai.chat.options.PortableChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.ollama.api.OllamaOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import java.util.Optional;

@RestController
public class IncidentStreamController {

    private static final Logger log = LoggerFactory.getLogger(IncidentStreamController.class);

    private final ChatModel chatModel;

    public IncidentStreamController(@Autowired(required = false) ChatModel chatModel) {
        this.chatModel = chatModel;
    }

    @GetMapping(value = "/api/v1/incident/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> streamIncident(
            @RequestParam String rawMessage,
            @RequestParam(defaultValue = "0.5") Double temp,
            @RequestParam(defaultValue = "1000") Integer maxTokens,
            ServerHttpResponse response) {

        log.info("Received request for streaming analysis. temp: {}, maxTokens: {}", temp, maxTokens);

        // Add header to bypass Nginx buffering for SSE
        if (response != null && response.getHeaders() != null) {
            response.getHeaders().add("X-Accel-Buffering", "no");
        }

        if (chatModel == null) {
            log.error("No active ChatModel Bean found to process stream.");
            return Flux.just(ServerSentEvent.<String>builder()
                    .event("error")
                    .data("ChatModel is not configured. Please active a valid LLM profile.")
                    .build());
        }

        // Determine dynamic chat options based on active ChatModel implementation
        ChatOptions chatOptions = buildChatOptions(temp, maxTokens);
        log.info("Applying dynamic chat options: {}", chatOptions.getClass().getSimpleName());

        Prompt prompt = new Prompt("Phân tích tin nhắn sự cố sau: " + rawMessage, chatOptions);

        return chatModel.stream(prompt)
                .map(chatResponse -> {
                    String content = "";
                    if (chatResponse.getResult() != null && chatResponse.getResult().getOutput() != null) {
                        content = chatResponse.getResult().getOutput().getContent();
                    }
                    return ServerSentEvent.<String>builder()
                            .data(content != null ? content : "")
                            .build();
                })
                .doOnStart(subscription -> log.info("SSE Stream started for rawMessage analysis."))
                .doOnComplete(() -> log.info("SSE Stream completed successfully."))
                .onErrorResume(ex -> {
                    log.error("Error occurred during SSE streaming: {}", ex.getMessage());
                    return Flux.just(ServerSentEvent.<String>builder()
                            .event("error")
                            .data("Stream interrupted: " + ex.getMessage())
                            .build());
                });
    }

    private ChatOptions buildChatOptions(Double temp, Integer maxTokens) {
        String className = chatModel.getClass().getSimpleName();
        log.info("Resolving ChatOptions for ChatModel: {}", className);

        // If OpenAiChatModel is active
        if (className.contains("OpenAiChatModel")) {
            return OpenAiChatOptions.builder()
                    .withTemperature(temp)
                    .withMaxTokens(maxTokens)
                    .build();
        }
        // If OllamaChatModel is active
        if (className.contains("OllamaChatModel")) {
            return OllamaOptions.builder()
                    .withTemperature(temp.floatValue()) // Ollama uses Float for temperature
                    .withNumPredict(maxTokens) // Ollama uses numPredict for maxTokens
                    .build();
        }

        // Fallback to portable options
        return PortableChatOptions.builder()
                .withTemperature(temp)
                .withMaxTokens(maxTokens)
                .build();
    }
}
