package tech.xingyunqi.template.platform.observability;

import io.sentry.EventProcessor;
import io.sentry.Hint;
import io.sentry.SentryEvent;
import org.jspecify.annotations.Nullable;
import org.slf4j.MDC;
import tech.xingyunqi.template.platform.web.RequestIds;

/** Sentry 事件带 {@code request_id} 标签（约定 §8）。 */
public final class SentryRequestIdProcessor implements EventProcessor {

    @Override
    public @Nullable SentryEvent process(SentryEvent event, Hint hint) {
        String requestId = MDC.get(RequestIds.MDC_KEY);
        if (requestId != null) {
            event.setTag(RequestIds.MDC_KEY, requestId);
        }
        return event;
    }
}
