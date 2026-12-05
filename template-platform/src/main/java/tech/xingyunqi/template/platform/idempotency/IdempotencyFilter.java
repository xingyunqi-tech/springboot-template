package tech.xingyunqi.template.platform.idempotency;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 携带 {@code Idempotency-Key} 的请求套上可重复读的请求体与可旁路复制的响应；{@link IdempotencyInterceptor} 确认 handler 标注 {@link Idempotent}
 * 后才读取请求体、开始复制响应，其余请求原样透传。
 */
public final class IdempotencyFilter extends OncePerRequestFilter {

    public static final String HEADER = "Idempotency-Key";

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return request.getHeader(HEADER) == null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        HttpServletRequest wrapped = isMultipart(request) ? request : new CachedBodyRequest(request);
        chain.doFilter(wrapped, new CapturingResponse(response));
    }

    static boolean isMultipart(HttpServletRequest request) {
        String type = request.getContentType();
        return type != null && type.toLowerCase(Locale.ROOT).startsWith(MediaType.MULTIPART_FORM_DATA_VALUE);
    }

    /** 首次调用 {@link #body()} 时把请求体读入内存（受 {@code BODY_LIMIT} 限制），之后可重复读取；未调用时直接透传。 */
    static final class CachedBodyRequest extends HttpServletRequestWrapper {

        private byte @Nullable [] body;
        private boolean streamed;

        CachedBodyRequest(HttpServletRequest request) {
            super(request);
        }

        byte[] body() throws IOException {
            byte[] read = body;
            if (read == null) {
                if (streamed) {
                    throw new IllegalStateException("Request body was read before the idempotency check");
                }
                read = super.getInputStream().readAllBytes();
                body = read;
            }
            return read;
        }

        @Override
        public ServletInputStream getInputStream() throws IOException {
            byte[] read = body;
            if (read == null) {
                streamed = true;
                return super.getInputStream();
            }
            ByteArrayInputStream input = new ByteArrayInputStream(read);
            return new ServletInputStream() {
                @Override
                public boolean isFinished() {
                    return input.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public int read() {
                    return input.read();
                }

                @Override
                public int read(byte[] buffer, int offset, int length) {
                    return input.read(buffer, offset, length);
                }
            };
        }

        @Override
        public BufferedReader getReader() throws IOException {
            if (body == null) {
                streamed = true;
                return super.getReader();
            }
            return new BufferedReader(new InputStreamReader(getInputStream(), charset(getCharacterEncoding())));
        }
    }

    /** {@link #capture()} 之后写出的字节在发送给客户端的同时复制一份，供保存。 */
    static final class CapturingResponse extends HttpServletResponseWrapper {

        private final ByteArrayOutputStream copy = new ByteArrayOutputStream();
        private boolean capturing;
        private @Nullable ServletOutputStream output;
        private @Nullable PrintWriter writer;

        CapturingResponse(HttpServletResponse response) {
            super(response);
        }

        void capture() {
            if (output != null || writer != null) {
                throw new IllegalStateException("Response body was written before the idempotency check");
            }
            capturing = true;
        }

        byte[] captured() {
            if (writer != null) {
                writer.flush();
            }
            return copy.toByteArray();
        }

        @Override
        public ServletOutputStream getOutputStream() throws IOException {
            if (!capturing) {
                return super.getOutputStream();
            }
            if (writer != null) {
                throw new IllegalStateException("getWriter() has already been called");
            }
            ServletOutputStream current = output;
            if (current == null) {
                current = new TeeOutputStream(super.getOutputStream(), copy);
                output = current;
            }
            return current;
        }

        @Override
        public PrintWriter getWriter() throws IOException {
            if (!capturing) {
                return super.getWriter();
            }
            if (output != null) {
                throw new IllegalStateException("getOutputStream() has already been called");
            }
            PrintWriter current = writer;
            if (current == null) {
                current = new PrintWriter(new OutputStreamWriter(
                        new TeeOutputStream(super.getOutputStream(), copy), charset(getCharacterEncoding())));
                writer = current;
            }
            return current;
        }

        @Override
        public void flushBuffer() throws IOException {
            if (writer != null) {
                writer.flush();
            }
            super.flushBuffer();
        }
    }

    private static final class TeeOutputStream extends ServletOutputStream {

        private final ServletOutputStream target;
        private final ByteArrayOutputStream copy;

        TeeOutputStream(ServletOutputStream target, ByteArrayOutputStream copy) {
            this.target = target;
            this.copy = copy;
        }

        @Override
        public void write(int b) throws IOException {
            target.write(b);
            copy.write(b);
        }

        @Override
        public void write(byte[] buffer, int offset, int length) throws IOException {
            target.write(buffer, offset, length);
            copy.write(buffer, offset, length);
        }

        @Override
        public void flush() throws IOException {
            target.flush();
        }

        @Override
        public void close() throws IOException {
            target.close();
        }

        @Override
        public boolean isReady() {
            return target.isReady();
        }

        @Override
        public void setWriteListener(WriteListener listener) {
            target.setWriteListener(listener);
        }
    }

    private static Charset charset(@Nullable String name) {
        return name == null ? StandardCharsets.UTF_8 : Charset.forName(name);
    }
}
