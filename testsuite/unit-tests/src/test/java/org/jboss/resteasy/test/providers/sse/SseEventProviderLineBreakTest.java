package org.jboss.resteasy.test.providers.sse;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.annotation.Annotation;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;

import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.ext.Providers;
import jakarta.ws.rs.sse.OutboundSseEvent;

import org.jboss.resteasy.plugins.providers.sse.OutboundSseEventImpl;
import org.jboss.resteasy.plugins.providers.sse.SseEventProvider;
import org.jboss.resteasy.spi.AsyncOutputStream;
import org.jboss.resteasy.spi.ResteasyProviderFactory;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks that a line break in the name, the id or the comment of an event does not add a field or an event to the
 * stream written by {@link SseEventProvider}.
 */
public class SseEventProviderLineBreakTest {

    private static final String[] LINE_BREAKS = { "\n", "\r", "\r\n" };

    @Test
    public void nameIsCutAtTheFirstLineBreak() throws Exception {
        for (String lineBreak : LINE_BREAKS) {
            OutboundSseEvent event = new OutboundSseEventImpl.BuilderImpl()
                    .name("a" + lineBreak + "data: injected" + lineBreak + lineBreak + "data: second event")
                    .data(String.class, "hello").build();
            String expected = "event: a\ndata: hello\n\n";
            Assertions.assertEquals(expected, write(event));
            Assertions.assertEquals(expected, asyncWrite(event));
        }
    }

    @Test
    public void idIsCutAtTheFirstLineBreak() throws Exception {
        for (String lineBreak : LINE_BREAKS) {
            OutboundSseEvent event = new OutboundSseEventImpl.BuilderImpl()
                    .id("1" + lineBreak + "data: injected" + lineBreak + lineBreak + "data: second event")
                    .data(String.class, "hello").build();
            String expected = "id: 1\ndata: hello\n\n";
            Assertions.assertEquals(expected, write(event));
            Assertions.assertEquals(expected, asyncWrite(event));
        }
    }

    @Test
    public void everyLineOfTheCommentIsAComment() throws Exception {
        for (String lineBreak : LINE_BREAKS) {
            OutboundSseEvent event = new OutboundSseEventImpl.BuilderImpl()
                    .comment("first" + lineBreak + "data: injected")
                    .data(String.class, "hello").build();
            String expected = ": first\n: data: injected\ndata: hello\n\n";
            Assertions.assertEquals(expected, write(event));
            Assertions.assertEquals(expected, asyncWrite(event));
        }
    }

    @Test
    public void valuesWithoutLineBreakAreNotChanged() throws Exception {
        OutboundSseEvent event = new OutboundSseEventImpl.BuilderImpl()
                .comment("a comment").name("a name").id("an id")
                .data(String.class, "hello").build();
        String expected = ": a comment\nevent: a name\nid: an id\ndata: hello\n\n";
        Assertions.assertEquals(expected, write(event));
        Assertions.assertEquals(expected, asyncWrite(event));
    }

    private static String write(OutboundSseEvent event) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new TestSseEventProvider().writeTo(event, event.getClass(), null, new Annotation[0],
                MediaType.SERVER_SENT_EVENTS_TYPE, new MultivaluedHashMap<>(), out);
        return out.toString(StandardCharsets.UTF_8);
    }

    private static String asyncWrite(OutboundSseEvent event) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        AsyncOutputStream asyncOut = new AsyncOutputStream() {
            @Override
            public CompletionStage<Void> asyncFlush() {
                return CompletableFuture.completedFuture(null);
            }

            @Override
            public CompletionStage<Void> asyncWrite(byte[] bytes, int offset, int length) {
                out.write(bytes, offset, length);
                return CompletableFuture.completedFuture(null);
            }

            @Override
            public void write(int b) {
                out.write(b);
            }
        };
        new TestSseEventProvider().asyncWriteTo(event, event.getClass(), null, new Annotation[0],
                MediaType.SERVER_SENT_EVENTS_TYPE, new MultivaluedHashMap<>(), asyncOut)
                .toCompletableFuture().get(10, TimeUnit.SECONDS);
        return out.toString(StandardCharsets.UTF_8);
    }

    private static class TestSseEventProvider extends SseEventProvider {
        TestSseEventProvider() {
            super((Providers) ResteasyProviderFactory.getInstance());
        }
    }
}
