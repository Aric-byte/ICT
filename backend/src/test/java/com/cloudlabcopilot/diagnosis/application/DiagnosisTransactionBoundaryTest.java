package com.cloudlabcopilot.diagnosis.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.AnswerView;
import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.AskRequest;
import com.cloudlabcopilot.diagnosis.domain.port.ChatProviderPort;

@SpringBootTest
@ActiveProfiles("test")
@DisplayName("诊断事务边界")
class DiagnosisTransactionBoundaryTest {

    @Autowired
    private DiagnosisService diagnosisService;

    @MockBean
    private ChatProviderPort chatProvider;

    @SpyBean
    private DiagnosisPersistenceService persistenceService;

    @Test
    @DisplayName("外部模型调用不持有事务，持久化在短事务内执行")
    void externalCallOutsideTransaction() {
        AtomicBoolean chatSawTransaction = new AtomicBoolean(true);
        AtomicBoolean persistSawTransaction = new AtomicBoolean(false);

        when(chatProvider.isConfigured()).thenReturn(true);
        when(chatProvider.chat(any())).thenAnswer(invocation -> {
            chatSawTransaction.set(TransactionSynchronizationManager.isActualTransactionActive());
            return null;
        });
        doAnswer(invocation -> {
                    persistSawTransaction.set(TransactionSynchronizationManager.isActualTransactionActive());
                    return true;
                })
                .when(persistenceService)
                .persist(anyString(), any(AskRequest.class), anyString(), any(AnswerView.class), anyString());

        AnswerView answer = diagnosisService.ask(
                new AskRequest(
                        "java.lang.NullPointerException: Cannot invoke \"String.trim()\" because \"token\" is null",
                        null,
                        null,
                        "JAVA",
                        null),
                "tx-probe");

        assertThat(answer).isNotNull();
        assertThat(chatSawTransaction).isFalse();
        assertThat(persistSawTransaction).isTrue();
    }
}
