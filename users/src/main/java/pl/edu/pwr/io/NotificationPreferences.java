package pl.edu.pwr.io;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "user_notification_preferences")
@Data
@NoArgsConstructor
public class NotificationPreferences {
    @Id
    private Long userId;

    private boolean channelPush = false;
    private boolean channelInApp = true;
    private boolean eventStatusChange = true;
    private boolean eventAuthorityReply = true;
    private boolean eventWeeklyDigest = false;

    public NotificationPreferences(Long userId) {
        this.userId = userId;
    }
}
