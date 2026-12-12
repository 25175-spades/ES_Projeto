package pt.uportalegre.estgd.ei.es.projeto.services.delivery;

import pt.uportalegre.estgd.ei.es.projeto.domain.Notification;
import pt.uportalegre.estgd.ei.es.projeto.domain.Recipient;

import java.util.List;

public interface NotificationSender {
    String send(Notification notification);

}
