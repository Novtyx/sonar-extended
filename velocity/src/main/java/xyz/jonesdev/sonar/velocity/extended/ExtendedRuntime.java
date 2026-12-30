/*
 * Sonar Extended additions, licensed under GPL-3.0-or-later.
 */
package xyz.jonesdev.sonar.velocity.extended;

import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.event.PostOrder;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.player.PlayerChooseInitialServerEvent;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.proxy.config.VelocityConfiguration;
import xyz.jonesdev.sonar.common.verification.TransferTarget;
import net.kyori.adventure.text.Component;
import xyz.jonesdev.sonar.velocity.SonarVelocityPlugin;

import java.net.InetSocketAddress;
import java.nio.file.Path;

public final class ExtendedRuntime {
  private static volatile ExtendedRuntime instance;
  private final SonarVelocityPlugin plugin;
  private final Path file;
  private volatile ExtendedSettings settings = ExtendedSettings.empty();

  private ExtendedRuntime(SonarVelocityPlugin plugin) {
    this.plugin = plugin;
    this.file = plugin.getDataDirectory().resolve("extended.properties");
  }

  public static void initialize(SonarVelocityPlugin plugin) {
    ExtendedRuntime runtime = new ExtendedRuntime(plugin);
    runtime.reload();
    runtime.refreshTransferSupport();
    instance = runtime;
    plugin.getServer().getEventManager().register(plugin, runtime);
    plugin.getServer().getCommandManager().register(
      plugin.getServer().getCommandManager().metaBuilder("sonarext").plugin(plugin).build(),
      new SimpleCommand() {
        @Override public boolean hasPermission(Invocation invocation) {
          return invocation.source().hasPermission("sonar.extended.admin");
        }
        @Override public void execute(Invocation invocation) {
          if (!hasPermission(invocation)) return;
          String[] args = invocation.arguments();
          if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            invocation.source().sendMessage(Component.text(runtime.reload()
              ? "Sonar Extended: settings reloaded." : "Sonar Extended: invalid settings; previous settings kept."));
          } else {
            ExtendedSettings s = runtime.settings;
            invocation.source().sendMessage(Component.text("Sonar Extended: whitelist=" + s.whitelistEnabled()
              + ", names=" + s.names().size() + ", routes=" + s.hostBackends().size() + ". /sonarext reload"));
          }
        }
        @Override public java.util.List<String> suggest(Invocation invocation) {
          return hasPermission(invocation) && invocation.arguments().length <= 1
            ? java.util.List.of("reload") : java.util.List.of();
        }
      });
  }

  private void refreshTransferSupport() {
    if (plugin.getServer().getConfiguration() instanceof VelocityConfiguration config) {
      TransferTarget.setOriginAcceptsTransfers(config.isAcceptTransfers());
      if (!config.isAcceptTransfers()) {
        plugin.getLogger().warn("Native transfer back to this proxy is disabled. Set accepts-transfers = true in [advanced] in velocity.toml, then restart Velocity.");
      }
    }
  }

  private synchronized boolean reload() {
    try {
      ExtendedSettings candidate = ExtendedSettings.load(file);
      if (candidate.whitelistEnabled() && !candidate.names().isEmpty()
        && !plugin.getServer().getConfiguration().isOnlineMode()) {
        plugin.getLogger().warn(candidate.allowOfflineMode()
          ? "UNSAFE: offline-mode whitelist is enabled. Nicknames are not authenticated."
          : "Whitelist bypass is disabled while Velocity online-mode is false.");
      }
      settings = candidate; // publish a complete immutable snapshot
      return true;
    } catch (Exception ex) {
      plugin.getLogger().error("Could not load extended.properties or whitelist.yml; keeping previous settings", ex);
      return false;
    }
  }

  public static boolean bypass(String username) {
    ExtendedRuntime runtime = instance;
    return runtime != null && runtime.settings.bypass(username, runtime.plugin.getServer().getConfiguration().isOnlineMode());
  }

  @Subscribe(order = PostOrder.LATE)
  public void chooseBackend(PlayerChooseInitialServerEvent event) {
    // Whitelisted players retain all native Velocity routing and auth behavior.
    if (bypass(event.getPlayer().getUsername())) return;
    String host = event.getPlayer().getVirtualHost().map(InetSocketAddress::getHostString).orElse(null);
    for (String name : settings.backends(host)) {
      RegisteredServer registered = plugin.getServer().getServer(name).orElse(null);
      if (registered != null) {
        event.setInitialServer(registered);
        return;
      }
    }
    // No configured registered backend: retain the original Velocity selection.
  }
}
