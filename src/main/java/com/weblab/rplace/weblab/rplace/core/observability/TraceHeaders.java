package com.weblab.rplace.weblab.rplace.core.observability;

import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The headers an outgoing call that does not go through Spring's HTTP clients needs
 * (the Nimbus token request to Keycloak): traceparent (and tracestate) of the current
 * span, and the request's X-Request-Id. Spring's RestTemplate and RestClient built from
 * Boot's builders carry traceparent without this. Empty when tracing is off and there
 * is no request.
 */
@Component
public class TraceHeaders {

    private final ObjectProvider<Tracer> tracer;

    private final ObjectProvider<Propagator> propagator;

    public TraceHeaders(ObjectProvider<Tracer> tracer, ObjectProvider<Propagator> propagator) {
        this.tracer = tracer;
        this.propagator = propagator;
    }

    public Map<String, String> current() {
        Map<String, String> headers = new LinkedHashMap<>();
        Tracer t = tracer.getIfAvailable();
        Propagator p = propagator.getIfAvailable();
        if (t != null && p != null && t.currentTraceContext().context() != null) {
            p.inject(t.currentTraceContext().context(), headers, Map::put);
        }
        String id = MDC.get(RequestIdFilter.MDC_KEY);
        if (id != null) {
            headers.put(RequestIdFilter.HEADER, id);
        }
        return headers;
    }
}
