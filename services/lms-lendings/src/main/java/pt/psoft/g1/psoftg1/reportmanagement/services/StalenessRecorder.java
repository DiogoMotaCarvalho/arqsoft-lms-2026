package pt.psoft.g1.psoftg1.reportmanagement.services;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import org.springframework.stereotype.Component;

@Component
public class StalenessRecorder {

    private final Timer timer;

    public StalenessRecorder(MeterRegistry registry) {
        this.timer =
                Timer.builder("lms.reports.staleness")
                        .description(
                                "Time from a lending event to its projection in the read model")
                        .publishPercentileHistogram()
                        .register(registry);
    }

    public void record(Duration staleness) {
        timer.record(staleness);
    }
}
