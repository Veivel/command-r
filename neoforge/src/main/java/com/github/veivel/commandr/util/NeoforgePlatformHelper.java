package com.github.veivel.commandr.util;

import java.nio.file.Path;

import com.github.veivel.commandr.util.common.PlatformHelper;

import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;

public class NeoforgePlatformHelper implements PlatformHelper {

  @Override
  public String getPlatformName() {
    return "neoforge";
  }

  @Override
  public boolean isModLoaded(String modId) {
    return ModList.get().isLoaded(modId);
  }

  @Override
  public Path getGamePath() {
    return FMLPaths.GAMEDIR.get();
  }
}
