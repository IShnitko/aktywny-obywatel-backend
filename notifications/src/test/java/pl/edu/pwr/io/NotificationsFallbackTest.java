package pl.edu.pwr.io;

import org.junit.jupiter.api.Test;
import pl.edu.pwr.io.events.ComplaintRoutedEvent;

import static org.mockito.Mockito.*;

class NotificationsFallbackTest {
    @Test
    void sendsEmailWhenPushDeliveryFailed() {
        EmailSender emailSender = mock(EmailSender.class);
        NotificationsService service = new NotificationsService(emailSender);

        service.onComplaintRouted(new ComplaintRoutedEvent(11L, "Roads", "roads@example.test", "roads", false));

        verify(emailSender).send(eq("roads@example.test"), contains("#11"), anyString());
    }

    @Test
    void skipsEmailWhenPushDeliverySucceeded() {
        EmailSender emailSender = mock(EmailSender.class);
        NotificationsService service = new NotificationsService(emailSender);

        service.onComplaintRouted(new ComplaintRoutedEvent(12L, "Roads", "roads@example.test", "roads", true));

        verifyNoInteractions(emailSender);
    }
}
