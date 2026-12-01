package com.wormzjl.icheme.client;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** The safety sign card's texts (S-A): every key it names has its English line. */
class SignCardTest {
    @Test
    void everyKeyTheCardNamesHasItsEnglishLine() throws Exception {
        var lang = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/icheme/lang/en_us.json"))).getAsJsonObject();
        for (var key : SignCard.keys()) assertTrue(lang.has(key), key);
        assertEquals(6 * 2 + 5, SignCard.keys().size());
    }
}
