package revxrsal.commands.stream;

import org.junit.jupiter.api.Test;
import revxrsal.commands.exception.InputParseException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StringStreamTest {

    @Test
    void failedPeekPreservesCursor() {
        MutableStringStream stream = StringStream.createMutable("say \"bad\\q\"", 4);

        assertThrows(InputParseException.class, stream.toImmutableView()::peekString);
        assertEquals(4, stream.position());
        assertEquals("\"bad\\q\"", stream.peekRemaining());
    }
}
