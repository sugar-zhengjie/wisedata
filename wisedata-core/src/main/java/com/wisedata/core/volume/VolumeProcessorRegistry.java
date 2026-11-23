package com.wisedata.core.volume;

import com.wisedata.common.exception.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class VolumeProcessorRegistry {

    private final List<VolumeProcessor> processors;

    public VolumeProcessor resolve(String contentType, String filename) {
        return processors.stream()
                .filter(p -> !(p instanceof PlaceholderVolumeProcessor))
                .filter(p -> p.supports(contentType, filename))
                .findFirst()
                .orElse(processors.stream()
                        .filter(p -> p instanceof PlaceholderVolumeProcessor)
                        .findFirst()
                        .orElseThrow(() -> new BizException("no processor for " + filename)));
    }
}