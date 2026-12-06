package com.weblab.rplace.weblab.rplace.core.observability;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.fasterxml.jackson.core.JsonGenerator;
import net.logstash.logback.composite.AbstractFieldJsonProvider;
import net.logstash.logback.composite.JsonWritingUtils;

import java.io.IOException;

/**
 * The level of a JSON log line in the platform's words (debug, info, warn, error; lower
 * case), where logstash-logback-encoder would write INFO or WARN. TRACE counts as debug.
 */
public class LevelJsonProvider extends AbstractFieldJsonProvider<ILoggingEvent> {

    public LevelJsonProvider() {
        setFieldName("level");
    }

    @Override
    public void writeTo(JsonGenerator generator, ILoggingEvent event) throws IOException {
        JsonWritingUtils.writeStringField(generator, getFieldName(), name(event.getLevel()));
    }

    static String name(Level level) {
        return switch (level.toInt()) {
            case Level.ERROR_INT -> "error";
            case Level.WARN_INT -> "warn";
            case Level.INFO_INT -> "info";
            default -> "debug";
        };
    }
}
