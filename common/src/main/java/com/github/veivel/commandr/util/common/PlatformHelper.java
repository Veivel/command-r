package com.github.veivel.commandr.util.common;

import java.nio.file.Path;

// copied shamelessly from:
// https://github.com/illusivesoulworks/cherishedworlds/blob/26.x/common/src/main/java/com/illusivesoulworks/cherishedworlds/platform/services/IPlatformHelper.java

public interface PlatformHelper {
    String getPlatformName();

    boolean isModLoaded(String modId);

    Path getGamePath();
}
