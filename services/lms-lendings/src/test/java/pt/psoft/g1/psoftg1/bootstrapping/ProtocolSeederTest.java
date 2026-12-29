package pt.psoft.g1.psoftg1.bootstrapping;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ProtocolSeederTest {

    @Test
    void ensureIsbnsMatchTheLoadTestSeed() {
        assertEquals("9781000000016", ProtocolSeeder.isbn(1));
        assertEquals("9781000004373", ProtocolSeeder.isbn(437));
        assertEquals("9781000010008", ProtocolSeeder.isbn(1000));
    }

    @Test
    void ensureCopyIdsFollowTheLmsBooksConvention() {
        assertEquals("9781000000016-2", ProtocolSeeder.copyId(1, 2));
    }
}
