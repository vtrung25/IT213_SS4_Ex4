package com.example.demo;

import com.example.demo.controller.IncidentStreamController;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.ai.chat.prompt.ChatOptions;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.List;

@SpringBootApplication
public class DemoApplication {

	private static final Logger log = LoggerFactory.getLogger(DemoApplication.class);

	public static void main(String[] args) {
		SpringApplication.run(DemoApplication.class, args);
	}

	@Bean
	@ConditionalOnMissingBean(ChatModel.class)
	public ChatModel mockChatModel() {
		return new ChatModel() {
			@Override
			public ChatResponse call(org.springframework.ai.chat.prompt.Prompt prompt) {
				return new ChatResponse(List.of(new Generation("Mock complete response")));
			}

			@Override
			public Flux<ChatResponse> stream(org.springframework.ai.chat.prompt.Prompt prompt) {
				List<String> tokens = List.of(
						"Phân ", "tích: ", "Xe ", "tải ", "biển ", "29A-12345 ",
						"bị ", "hỏng ", "hộp ", "số ", "giữa ", "đường."
				);
				return Flux.fromIterable(tokens)
						.delayElements(Duration.ofMillis(50))
						.map(token -> new ChatResponse(List.of(new Generation(token))));
			}

			@Override
			public ChatOptions getDefaultOptions() {
				return null;
			}
		};
	}

	@Bean
	public CommandLineRunner testStreamEndpoint(IncidentStreamController controller) {
		return args -> {
			log.info("=================================================================");
			log.info("STARTING STREAM API REACTIVE TESTING");
			log.info("=================================================================");

			controller.streamIncident("Xe tai 29A-12345 hong may tren cao toc", 0.7, 500, null)
					.doOnNext(event -> log.info("Received SSE token: '{}'", event.data()))
					.doOnComplete(() -> {
						log.info("=================================================================");
						log.info("STREAM API REACTIVE TESTING COMPLETE");
						log.info("=================================================================");
					})
					.blockLast();
		};
	}
}
