package com.github.veivel.commandr.util;

import java.nio.file.Path;

import com.github.veivel.commandr.util.common.PlatformHelper;

import net.fabricmc.loader.api.FabricLoader;

public class FabricPlatformHelper implements PlatformHelper {

  @Override
  public String getPlatformName() {
    return "fabric";
  }

  @Override
  public boolean isModLoaded(String modId) {
    return FabricLoader.getInstance().isModLoaded(modId);
  }

  @Override
  public Path getGamePath() {
    return FabricLoader.getInstance().getGameDir();
  }
}
