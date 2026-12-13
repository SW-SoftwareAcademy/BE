package com.jogakbo.domain.participation.service;

import com.jogakbo.domain.participation.repository.ParticipationPaymentRepository;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CardApprovalRecoverySchedulerTest {
    @Test
    void failedLookupDoesNotBlockOtherPaymentsAndCursorRestartsAfterLastPage() {
        var payments=mock(ParticipationPaymentRepository.class);
        var checkout=mock(CardCheckoutService.class);
        when(payments.findApprovalRecoveryCandidates(anyLong(),any()))
                .thenReturn(List.of(2L,5L)).thenReturn(List.of()).thenReturn(List.of(2L));
        when(checkout.recoverApprovedPayment(2L)).thenThrow(new IllegalStateException("provider unavailable"));
        var scheduler=new CardApprovalRecoveryScheduler(payments,checkout);
        scheduler.recover();
        scheduler.recover();
        scheduler.recover();
        verify(checkout).recoverApprovedPayment(5L);
        verify(payments,times(2)).findApprovalRecoveryCandidates(eq(0L),any());
        verify(payments).findApprovalRecoveryCandidates(eq(5L),any());
        verify(checkout,times(2)).recoverApprovedPayment(2L);
    }
}
