package com.cacheguard.service;

import com.cacheguard.model.AnomalySignal;
import org.springframework.stereotype.Service;

/** Builds an event's anomaly signal from the values captured when it was recorded. */
@Service
public class AnomalyDetectionService {

    public AnomalySignal evaluate(int deviceCountAtRecord, boolean knownCredential) {
        return new AnomalySignal(deviceCountAtRecord, knownCredential);
    }
}
