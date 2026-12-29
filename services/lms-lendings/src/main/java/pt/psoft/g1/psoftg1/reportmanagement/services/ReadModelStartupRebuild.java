package pt.psoft.g1.psoftg1.reportmanagement.services;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Order(10)
@ConditionalOnProperty(name = "lms.read-model.rebuild-on-start", havingValue = "true")
public class ReadModelStartupRebuild implements CommandLineRunner {

    private static final Logger LOG = LoggerFactory.getLogger(ReadModelStartupRebuild.class);

    private final ReadModelRebuilder rebuilder;

    @Override
    public void run(final String... args) {
        LOG.info("Read model rebuilt from {} lendings", rebuilder.rebuild());
    }
}
