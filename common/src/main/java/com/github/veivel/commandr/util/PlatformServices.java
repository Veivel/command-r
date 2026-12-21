package com.github.veivel.commandr.util;

import com.github.veivel.commandr.Commandr;
import com.github.veivel.commandr.util.common.PlatformHelper;
import java.util.ServiceLoader;

public class PlatformServices {

    public static final PlatformHelper PLATFORM_HELPER = load(
        PlatformHelper.class
    );

    public static <T> T load(Class<T> clazz) {
        // load the PlatformHelper service from the META-INF/services provider
        final T loadedService = ServiceLoader.load(
            clazz,
            PlatformServices.class.getClassLoader()
        )
            .findFirst()
            .orElseThrow(() ->
                new NullPointerException(
                    "Failed to load service for " + clazz.getName()
                )
            );
        Commandr.logger.debug("Loaded {} for service {}", loadedService, clazz);
        return loadedService;
    }
}
