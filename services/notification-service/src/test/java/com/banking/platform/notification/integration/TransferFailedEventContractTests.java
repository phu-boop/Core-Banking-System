package com.banking.platform.notification.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.banking.platform.notification.application.NotificationService;
import com.banking.platform.notification.application.port.out.NotificationRepository;
import com.banking.platform.notification.domain.TransferFailedEvent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class TransferFailedEventContractTests {
    private static final ObjectMapper MAPPER = new ObjectMapper().findAndRegisterModules();

    private Path repositoryRoot() {
        String basedir = System.getProperty("notification.service.basedir");
        assertThat(basedir).isNotNull();
        return Path.of(basedir).getParent().getParent();
    }

    private JsonNode descriptor() throws Exception {
        return MAPPER.readTree(Files.readString(
                repositoryRoot().resolve("docs/specs/testing-strategy/contracts/transfer-failed-event.json")));
    }

    private List<String> descriptorFields(JsonNode descriptor) {
        List<String> fields = new ArrayList<>();
        descriptor.get("fields").forEach(node -> fields.add(node.asText()));
        return fields;
    }

    @Test
    void producerOutboxPayloadAndConsumerRecordMatchDescriptorFields() throws Exception {
        JsonNode descriptor = descriptor();
        List<String> expected = descriptorFields(descriptor);

        String producer = Files.readString(repositoryRoot().resolve(descriptor.get("producer").asText()));
        Matcher method = Pattern.compile(
                "void\\s+" + descriptor.get("producerMethod").asText() + "\\s*\\(([\\s\\S]*?)\\)\\s*\\{",
                Pattern.MULTILINE).matcher(producer);
        assertThat(method.find()).isTrue();
        String body = producer.substring(method.end());
        Matcher buildObject = Pattern.compile("jsonb_build_object\\s*\\(([\\s\\S]*?)\\)",
                Pattern.MULTILINE).matcher(body);
        assertThat(buildObject.find()).isTrue();
        Pattern key = Pattern.compile(
                "'([A-Za-z0-9_]+)'\\s*,\\s*(?:\\?(?:::[A-Za-z ]+)?|'[^']*'|\\d+)\\s*(?:,|$)");
        List<String> producerFields = new ArrayList<>();
        Matcher keyMatcher = key.matcher(buildObject.group(1));
        while (keyMatcher.find()) {
            producerFields.add(keyMatcher.group(1));
        }

        String consumer = Files.readString(repositoryRoot().resolve(descriptor.get("consumer").asText()));
        Matcher record = Pattern.compile("record\\s+TransferFailedEvent\\s*\\(([\\s\\S]*?)\\)\\s*\\{",
                Pattern.MULTILINE).matcher(consumer);
        assertThat(record.find()).isTrue();
        List<String> consumerFields = new ArrayList<>();
        for (String component : record.group(1).split(",")) {
            String trimmed = component.trim();
            if (!trimmed.isEmpty()) {
                consumerFields.add(trimmed.split("\\s+")[1].replace(")", ""));
            }
        }

        assertThat(producerFields).containsExactlyElementsOf(expected);
        assertThat(consumerFields).containsExactlyElementsOf(expected);
    }

    @Test
    void topicDefaultsMatchOnProducerPublisherAndConsumerListener() throws Exception {
        JsonNode descriptor = descriptor();
        String topic = descriptor.get("topic").asText();

        String publisher = Files.readString(repositoryRoot().resolve(descriptor.get("publisher").asText()));
        String listener = Files.readString(repositoryRoot().resolve(descriptor.get("listener").asText()));
        assertThat(publisher).contains("${transfer.events.topic:" + topic + "}");
        assertThat(listener).contains("${notification.kafka.topic:" + topic + "}");
    }

    @Test
    void validProducerPayloadIsAcceptedByConsumerService() throws Exception {
        JsonNode descriptor = descriptor();
        String payload = descriptor.get("validPayload").toString();

        TransferFailedEvent event = MAPPER.readValue(payload, TransferFailedEvent.class);
        NotificationRepository repository = mock(NotificationRepository.class);
        new NotificationService(repository).recordTransferFailed(event);

        assertThat(event.eventType()).isEqualTo(descriptor.get("eventType").asText());
        assertThat(event.schemaVersion()).isEqualTo(descriptor.get("schemaVersion").asInt());
        assertThat(event.failureCode()).isEqualTo("INSUFFICIENT_FUNDS");
        verify(repository).recordTransferFailure(
                org.mockito.ArgumentMatchers.eq(event.eventId()),
                anyString(), anyString(), any(),
                org.mockito.ArgumentMatchers.eq(event.transferId()),
                org.mockito.ArgumentMatchers.eq(event.failureCode()),
                org.mockito.ArgumentMatchers.eq(event.occurredAt()));
    }

    @Test
    void incompatibleProducerPayloadsAreRejectedFailClosed() throws Exception {
        JsonNode descriptor = descriptor();
        NotificationRepository repository = mock(NotificationRepository.class);
        NotificationService service = new NotificationService(repository);

        for (JsonNode rejection : descriptor.get("rejectedPayloads")) {
            com.fasterxml.jackson.databind.node.ObjectNode mutated =
                    ((com.fasterxml.jackson.databind.node.ObjectNode)
                            descriptor.get("validPayload").deepCopy());
            String field = rejection.get("field").asText();
            if (rejection.get("value").isNumber()) {
                mutated.put(field, rejection.get("value").asInt());
            } else {
                mutated.put(field, rejection.get("value").asText());
            }
            TransferFailedEvent event = MAPPER.treeToValue(mutated, TransferFailedEvent.class);
            assertThatThrownBy(() -> service.recordTransferFailed(event))
                    .as(rejection.get("case").asText())
                    .isInstanceOf(IllegalArgumentException.class);
        }
        verifyNoInteractions(repository);
    }
}
