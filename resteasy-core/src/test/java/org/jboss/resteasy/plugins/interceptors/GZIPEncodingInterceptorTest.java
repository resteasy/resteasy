package org.jboss.resteasy.plugins.interceptors;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.zip.GZIPInputStream;

import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.ext.WriterInterceptorContext;

import org.jboss.resteasy.core.Headers;
import org.jboss.resteasy.spi.AsyncOutputStream;
import org.jboss.resteasy.spi.AsyncWriterInterceptorContext;
import org.jboss.resteasy.spi.BlockingAsyncOutputStream;
import org.jboss.resteasy.spi.EntityOutputStream;
import org.jboss.resteasy.spi.config.SizeUnit;
import org.jboss.resteasy.spi.config.Threshold;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.internal.util.io.IOUtil;

public class GZIPEncodingInterceptorTest {
    private Headers<Object> headers;
    private WriterInterceptorContext context;
    private AsyncWriterInterceptorContext asyncContext;
    private CompletionStage<Void> asyncContextProceedResult;
    private GZIPEncodingInterceptor interceptor;

    @BeforeEach
    public void setUp() {
        headers = mock(Headers.class);
        context = mock(WriterInterceptorContext.class);
        when(context.getHeaders()).thenReturn(headers);
        asyncContext = mock(AsyncWriterInterceptorContext.class);
        when(asyncContext.getHeaders()).thenReturn(headers);
        asyncContextProceedResult = CompletableFuture.completedFuture(null);
        interceptor = new GZIPEncodingInterceptor();
    }

    @Test
    public void testAroundWriteToWhenNoHeader() throws IOException {
        interceptor.aroundWriteTo(context);
        verify(context).proceed();
        verify(headers, never()).remove(anyString());
        verify(context, never()).setOutputStream(any(OutputStream.class));
    }

    @Test
    public void testAroundWriteToWhenNoGzipEncoding() throws IOException {
        when(headers.getFirst(HttpHeaders.CONTENT_ENCODING)).thenReturn("deflate");
        interceptor.aroundWriteTo(context);
        verify(context).proceed();
        verify(headers, never()).remove(anyString());
        verify(context, never()).setOutputStream(any(OutputStream.class));
    }

    @Test
    public void testAroundWriteToWhenGzipEncoding() throws IOException {
        when(headers.getFirst(HttpHeaders.CONTENT_ENCODING)).thenReturn("gzip");
        OutputStream originalStream = mock(OutputStream.class);
        when(context.getOutputStream()).thenReturn(originalStream);
        ArgumentCaptor<OutputStream> outputStreamCaptor = ArgumentCaptor.forClass(OutputStream.class);

        interceptor.aroundWriteTo(context);

        verify(context).proceed();
        verify(headers).remove(HttpHeaders.CONTENT_LENGTH);
        verify(context, times(2)).setOutputStream(outputStreamCaptor.capture());
        assertTrue(outputStreamCaptor.getAllValues().get(0) instanceof GZIPEncodingInterceptor.CommittedGZIPOutputStream);
        assertEquals(originalStream, outputStreamCaptor.getAllValues().get(1));
    }

    @Test
    public void testAroundWriteToPreservesProceedFailureWhenFinishFails() throws IOException {
        when(headers.getFirst(HttpHeaders.CONTENT_ENCODING)).thenReturn("gzip");
        IOException finishFailure = new IOException("finish failed");
        OutputStream originalStream = failingOutputStreamAfterHeader(finishFailure);
        trackOutputStream(originalStream);
        IllegalStateException proceedFailure = new IllegalStateException("write failed");
        doAnswer(invocation -> {
            context.getOutputStream().write(new byte[] { 1 });
            throw proceedFailure;
        }).when(context).proceed();

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> interceptor.aroundWriteTo(context));

        assertSame(proceedFailure, thrown);
        assertSame(finishFailure, thrown.getSuppressed()[0]);
        assertSame(originalStream, context.getOutputStream());
    }

    @Test
    public void testAroundWriteToPropagatesFinishFailureAndRestoresStream() throws IOException {
        when(headers.getFirst(HttpHeaders.CONTENT_ENCODING)).thenReturn("gzip");
        IOException finishFailure = new IOException("finish failed");
        OutputStream originalStream = failingOutputStreamAfterHeader(finishFailure);
        trackOutputStream(originalStream);
        doAnswer(invocation -> {
            context.getOutputStream().write(new byte[] { 1 });
            return null;
        }).when(context).proceed();

        IOException thrown = assertThrows(IOException.class, () -> interceptor.aroundWriteTo(context));

        assertSame(finishFailure, thrown);
        assertSame(originalStream, context.getOutputStream());
    }

    @Test
    public void testAroundWriteToPreservesEntityFileLimitFailure(@TempDir Path tempDir) throws IOException {
        when(headers.getFirst(HttpHeaders.CONTENT_ENCODING)).thenReturn("gzip");
        Threshold memoryLimit = Threshold.of(32, SizeUnit.BYTE);
        Threshold fileLimit = Threshold.of(128, SizeUnit.BYTE);
        try (EntityOutputStream originalStream = new EntityOutputStream(memoryLimit, tempDir, fileLimit, () -> "gzip-test")) {
            trackOutputStream(originalStream);
            byte[] content = new byte[131072];
            new Random(42).nextBytes(content);
            doAnswer(invocation -> {
                context.getOutputStream().write(content);
                context.getOutputStream().flush();
                return null;
            }).when(context).proceed();

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> interceptor.aroundWriteTo(context));

            assertTrue(thrown.getMessage().contains("RESTEASY005081"));
            assertTrue(originalStream.isClosed());
            assertEquals(1, thrown.getSuppressed().length);
            assertTrue(thrown.getSuppressed()[0].getMessage().contains("RESTEASY003292"));
            assertSame(originalStream, context.getOutputStream());
        }
    }

    @Test
    public void testAsyncAroundWriteToPreservesProceedFailureWhenFinishFails() {
        when(headers.getFirst(HttpHeaders.CONTENT_ENCODING)).thenReturn("gzip");
        IOException finishFailure = new IOException("finish failed");
        AsyncOutputStream originalStream = failingAsyncOutputStreamAfterHeader(finishFailure);
        trackAsyncOutputStream(originalStream);
        IllegalStateException proceedFailure = new IllegalStateException("write failed");
        doAnswer(invocation -> {
            asyncContext.getAsyncOutputStream().write(new byte[] { 1 });
            return CompletableFuture.failedFuture(proceedFailure);
        }).when(asyncContext).asyncProceed();

        CompletionException thrown = assertThrows(CompletionException.class,
                () -> interceptor.asyncAroundWriteTo(asyncContext).toCompletableFuture().join());

        assertSame(proceedFailure, thrown.getCause());
        assertEquals(1, proceedFailure.getSuppressed().length);
        assertSame(finishFailure, unwrapCompletionCause(proceedFailure.getSuppressed()[0]));
        assertSame(originalStream, asyncContext.getAsyncOutputStream());
    }

    @Test
    public void testAsyncAroundWriteToWaitsForProceedAndPropagatesFailure() {
        when(headers.getFirst(HttpHeaders.CONTENT_ENCODING)).thenReturn("gzip");
        AsyncOutputStream originalStream = new BlockingAsyncOutputStream(new ByteArrayOutputStream());
        trackAsyncOutputStream(originalStream);
        CompletableFuture<Void> proceed = new CompletableFuture<>();
        when(asyncContext.asyncProceed()).thenReturn(proceed);
        IllegalStateException proceedFailure = new IllegalStateException("write failed");

        CompletableFuture<Void> result = interceptor.asyncAroundWriteTo(asyncContext).toCompletableFuture();
        assertFalse(result.isDone());
        assertTrue(asyncContext.getAsyncOutputStream() instanceof GZIPEncodingInterceptor.CommittedGZIPOutputStream);
        proceed.completeExceptionally(proceedFailure);

        CompletionException thrown = assertThrows(CompletionException.class, result::join);
        assertSame(proceedFailure, thrown.getCause());
        assertEquals(0, proceedFailure.getSuppressed().length);
        assertSame(originalStream, asyncContext.getAsyncOutputStream());
    }

    @Test
    public void testAsyncAroundWriteToPreservesWrappedFailureAndSuppressedExceptions() {
        when(headers.getFirst(HttpHeaders.CONTENT_ENCODING)).thenReturn("gzip");
        IOException finishFailure = new IOException("finish failed");
        AsyncOutputStream originalStream = failingAsyncOutputStreamAfterHeader(finishFailure);
        trackAsyncOutputStream(originalStream);
        CompletionException proceedFailure = new CompletionException(new IllegalStateException("write failed"));
        RuntimeException existingSuppressed = new RuntimeException("earlier failure");
        proceedFailure.addSuppressed(existingSuppressed);
        doAnswer(invocation -> {
            asyncContext.getAsyncOutputStream().write(new byte[] { 1 });
            return CompletableFuture.failedFuture(proceedFailure);
        }).when(asyncContext).asyncProceed();

        CompletionException thrown = assertThrows(CompletionException.class,
                () -> interceptor.asyncAroundWriteTo(asyncContext).toCompletableFuture().join());

        assertSame(proceedFailure, thrown);
        assertEquals(2, thrown.getSuppressed().length);
        assertSame(existingSuppressed, thrown.getSuppressed()[0]);
        assertSame(finishFailure, unwrapCompletionCause(thrown.getSuppressed()[1]));
        assertSame(originalStream, asyncContext.getAsyncOutputStream());
    }

    @Test
    public void testAsyncAroundWriteToPreservesPrimaryFailureWhenFinishThrowsSameFailure() {
        when(headers.getFirst(HttpHeaders.CONTENT_ENCODING)).thenReturn("gzip");
        IOException failure = new IOException("write and finish failed");
        AsyncOutputStream originalStream = failingAsyncOutputStreamAfterHeader(failure);
        trackAsyncOutputStream(originalStream);
        doAnswer(invocation -> {
            asyncContext.getAsyncOutputStream().write(new byte[] { 1 });
            return CompletableFuture.failedFuture(failure);
        }).when(asyncContext).asyncProceed();

        CompletionException thrown = assertThrows(CompletionException.class,
                () -> interceptor.asyncAroundWriteTo(asyncContext).toCompletableFuture().join());

        assertSame(failure, thrown.getCause());
        assertEquals(1, failure.getSuppressed().length);
        assertSame(failure, unwrapCompletionCause(failure.getSuppressed()[0]));
        assertSame(originalStream, asyncContext.getAsyncOutputStream());
    }

    @Test
    public void testAsyncAroundWriteToSuppressesRestoreFailure() {
        when(headers.getFirst(HttpHeaders.CONTENT_ENCODING)).thenReturn("gzip");
        AsyncOutputStream originalStream = new BlockingAsyncOutputStream(new ByteArrayOutputStream());
        when(asyncContext.getAsyncOutputStream()).thenReturn(originalStream);
        IllegalStateException proceedFailure = new IllegalStateException("write failed");
        IllegalStateException restoreFailure = new IllegalStateException("restore failed");
        when(asyncContext.asyncProceed()).thenReturn(CompletableFuture.failedFuture(proceedFailure));
        doAnswer(invocation -> {
            if (invocation.getArgument(0) == originalStream) {
                throw restoreFailure;
            }
            return null;
        }).when(asyncContext).setAsyncOutputStream(any(AsyncOutputStream.class));

        CompletionException thrown = assertThrows(CompletionException.class,
                () -> interceptor.asyncAroundWriteTo(asyncContext).toCompletableFuture().join());

        assertSame(proceedFailure, thrown.getCause());
        assertArrayEquals(new Throwable[] { restoreFailure }, proceedFailure.getSuppressed());
        verify(asyncContext).setAsyncOutputStream(originalStream);
    }

    @Test
    public void testAsyncAroundWriteToProducesValidGzipAfterPendingProceed() throws IOException {
        when(headers.getFirst(HttpHeaders.CONTENT_ENCODING)).thenReturn("gzip");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        AsyncOutputStream originalStream = new BlockingAsyncOutputStream(bytes);
        trackAsyncOutputStream(originalStream);
        CompletableFuture<Void> proceed = new CompletableFuture<>();
        when(asyncContext.asyncProceed()).thenReturn(proceed);
        byte[] content = "async gzip response".getBytes(StandardCharsets.UTF_8);

        CompletableFuture<Void> result = interceptor.asyncAroundWriteTo(asyncContext).toCompletableFuture();
        asyncContext.getAsyncOutputStream().write(content);
        assertFalse(result.isDone());
        proceed.complete(null);
        result.join();

        assertSame(originalStream, asyncContext.getAsyncOutputStream());
        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            assertArrayEquals(content, gzip.readAllBytes());
        }
    }

    @Test
    public void testAsyncAroundWriteToPropagatesFinishFailureAndRestoresStream() {
        when(headers.getFirst(HttpHeaders.CONTENT_ENCODING)).thenReturn("gzip");
        IOException finishFailure = new IOException("finish failed");
        AsyncOutputStream originalStream = failingAsyncOutputStreamAfterHeader(finishFailure);
        trackAsyncOutputStream(originalStream);
        doAnswer(invocation -> {
            asyncContext.getAsyncOutputStream().write(new byte[] { 1 });
            return CompletableFuture.completedFuture(null);
        }).when(asyncContext).asyncProceed();

        CompletionException thrown = assertThrows(CompletionException.class,
                () -> interceptor.asyncAroundWriteTo(asyncContext).toCompletableFuture().join());

        assertSame(finishFailure, thrown.getCause());
        assertSame(originalStream, asyncContext.getAsyncOutputStream());
    }

    @Test
    public void testCommittedGzipAsyncOutputStreamWrite() throws Exception {
        ByteArrayOutputStream originalStream = new ByteArrayOutputStream();
        var gzipStream = new GZIPEncodingInterceptor.CommittedGZIPOutputStream(originalStream, null);
        String plainContent = "This is a sample plain text response content";

        gzipStream.write(plainContent.getBytes(StandardCharsets.UTF_8));
        gzipStream.flush();
        gzipStream.finish();

        try (InputStream inputStream = new GZIPInputStream(new ByteArrayInputStream(originalStream.toByteArray()))) {
            String ungzippedContent = IOUtil.readLines(inputStream).stream()
                    .collect(Collectors.joining(System.lineSeparator()));
            assertEquals(plainContent, ungzippedContent);
        }
    }

    @Test
    public void testAsyncAroundWriteToWhenNoHeader() {
        when(asyncContext.asyncProceed()).thenReturn(asyncContextProceedResult);

        CompletionStage<Void> result = interceptor.asyncAroundWriteTo(asyncContext);

        assertEquals(asyncContextProceedResult, result);
        verify(headers, never()).remove(anyString());
        verify(asyncContext, never()).setAsyncOutputStream(any(AsyncOutputStream.class));
    }

    @Test
    public void testAsyncAroundWriteToWhenNoGzipEncoding() {
        when(headers.getFirst(HttpHeaders.CONTENT_ENCODING)).thenReturn("deflate");
        when(asyncContext.asyncProceed()).thenReturn(asyncContextProceedResult);

        CompletionStage<Void> result = interceptor.asyncAroundWriteTo(asyncContext);

        assertEquals(asyncContextProceedResult, result);
        verify(headers, never()).remove(anyString());
        verify(asyncContext, never()).setAsyncOutputStream(any(AsyncOutputStream.class));
    }

    @Test
    public void testAsyncAroundWriteToWhenGzipEncoding() throws ExecutionException, InterruptedException {
        when(headers.getFirst(HttpHeaders.CONTENT_ENCODING)).thenReturn("gzip");
        AsyncOutputStream originalStream = mock(AsyncOutputStream.class);
        when(asyncContext.getAsyncOutputStream()).thenReturn(originalStream);
        when(asyncContext.asyncProceed()).thenReturn(asyncContextProceedResult);
        ArgumentCaptor<AsyncOutputStream> asyncOutputStreamCaptor = ArgumentCaptor.forClass(AsyncOutputStream.class);

        CompletionStage<Void> result = interceptor.asyncAroundWriteTo(asyncContext);
        result.toCompletableFuture().get();

        assertNotEquals(asyncContextProceedResult, result);
        verify(headers).remove(HttpHeaders.CONTENT_LENGTH);
        verify(asyncContext, times(2)).setAsyncOutputStream(asyncOutputStreamCaptor.capture());
        assertTrue(asyncOutputStreamCaptor.getAllValues().get(0) instanceof GZIPEncodingInterceptor.CommittedGZIPOutputStream);
        assertEquals(originalStream, asyncOutputStreamCaptor.getAllValues().get(1));
    }

    @Test
    public void testCommittedGzipAsyncOutputStreamAsyncWrite() throws Exception {
        ByteArrayOutputStream originalStream = new ByteArrayOutputStream();
        var gzipStream = new GZIPEncodingInterceptor.CommittedGZIPOutputStream(originalStream, null);
        String plainContent = "This is a sample plain text response content";

        gzipStream.asyncWrite(plainContent.getBytes(StandardCharsets.UTF_8))
                .thenCompose(v -> gzipStream.asyncFlush())
                .toCompletableFuture()
                .get();
        gzipStream.finish();

        try (InputStream inputStream = new GZIPInputStream(new ByteArrayInputStream(originalStream.toByteArray()))) {
            String ungzippedContent = IOUtil.readLines(inputStream).stream()
                    .collect(Collectors.joining(System.lineSeparator()));
            assertEquals(plainContent, ungzippedContent);
        }
    }

    private static Throwable unwrapCompletionCause(Throwable failure) {
        while (failure instanceof CompletionException && failure.getCause() != null) {
            failure = failure.getCause();
        }
        return failure;
    }

    private void trackOutputStream(OutputStream originalStream) {
        AtomicReference<OutputStream> currentStream = new AtomicReference<>(originalStream);
        when(context.getOutputStream()).thenAnswer(invocation -> currentStream.get());
        doAnswer(invocation -> {
            currentStream.set(invocation.getArgument(0));
            return null;
        }).when(context).setOutputStream(any(OutputStream.class));
    }

    private void trackAsyncOutputStream(AsyncOutputStream originalStream) {
        AtomicReference<AsyncOutputStream> currentStream = new AtomicReference<>(originalStream);
        when(asyncContext.getAsyncOutputStream()).thenAnswer(invocation -> currentStream.get());
        doAnswer(invocation -> {
            currentStream.set(invocation.getArgument(0));
            return null;
        }).when(asyncContext).setAsyncOutputStream(any(AsyncOutputStream.class));
    }

    private static OutputStream failingOutputStreamAfterHeader(IOException failure) {
        return new OutputStream() {
            private boolean headerWritten;

            private void writeAttempt() throws IOException {
                if (headerWritten) {
                    throw failure;
                }
                headerWritten = true;
            }

            @Override
            public void write(int b) throws IOException {
                writeAttempt();
            }

            @Override
            public void write(byte[] b, int off, int len) throws IOException {
                writeAttempt();
            }
        };
    }

    private static AsyncOutputStream failingAsyncOutputStreamAfterHeader(IOException failure) {
        OutputStream outputStream = failingOutputStreamAfterHeader(failure);
        return new AsyncOutputStream() {
            @Override
            public void write(int b) throws IOException {
                outputStream.write(b);
            }

            @Override
            public void write(byte[] b, int off, int len) throws IOException {
                outputStream.write(b, off, len);
            }

            @Override
            public CompletionStage<Void> asyncFlush() {
                return CompletableFuture.completedFuture(null);
            }

            @Override
            public CompletionStage<Void> asyncWrite(byte[] bytes, int offset, int length) {
                try {
                    write(bytes, offset, length);
                    return CompletableFuture.completedFuture(null);
                } catch (IOException e) {
                    return CompletableFuture.failedFuture(e);
                }
            }
        };
    }
}
