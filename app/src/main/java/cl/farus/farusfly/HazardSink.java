package cl.farus.farusfly;

import java.util.List;

/** Receives advisory hazard events. Implementations must never throw or block. */
public interface HazardSink {
    void onHazards(List<HazardEvent> events);
}
