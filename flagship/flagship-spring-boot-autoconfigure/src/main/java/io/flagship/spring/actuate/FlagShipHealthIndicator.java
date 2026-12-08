package io.flagship.spring.actuate;

import io.flagship.client.ClientStatus;
import io.flagship.client.FlagShipClient;
import org.springframework.boot.actuate.health.AbstractHealthIndicator;
import org.springframework.boot.actuate.health.Health;

/**
 * Reports the client's sync state as health details but always stays UP: a flag-server outage must
 * not make orchestrators restart healthy application instances (that would turn a FlagShip outage
 * into everyone's outage, the exact failure the project exists to avoid).
 */
public class FlagShipHealthIndicator extends AbstractHealthIndicator {
    private final FlagShipClient client;

    public FlagShipHealthIndicator(FlagShipClient client) {
        this.client = client;
    }

    @Override
    protected void doHealthCheck(Health.Builder builder) {
        ClientStatus s = client.status();
        builder.up()
                .withDetail("connection", s.connection())
                .withDetail("snapshotSource", s.source())
                .withDetail("snapshotVersion", s.snapshotVersion())
                .withDetail("flags", s.flagVersions().size())
                .withDetail("lastSync", String.valueOf(s.lastSync()));
    }
}
