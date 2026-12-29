package pt.psoft.g1.psoftg1.reportmanagement.services;

import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ReadModelStartupRebuildTest {

    @Mock private ReadModelRebuilder rebuilder;

    @InjectMocks private ReadModelStartupRebuild startupRebuild;

    @Test
    void ensureStartupReplaysTheWriteModel() {
        startupRebuild.run();

        verify(rebuilder).rebuild();
    }
}
