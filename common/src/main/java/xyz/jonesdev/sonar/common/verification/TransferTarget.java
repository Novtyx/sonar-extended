/*
 * Sonar Extended additions, licensed under GPL-3.0-or-later.
 */
package xyz.jonesdev.sonar.common.verification;

import io.netty.util.AttributeKey;

public record TransferTarget(String host, int port) {
  public static final AttributeKey<Integer> HANDSHAKE_PORT = AttributeKey.valueOf("sonar.extended.handshake-port");
  private static volatile boolean originAcceptsTransfers = true;

  public static void setOriginAcceptsTransfers(boolean enabled) { originAcceptsTransfers = enabled; }

  public static boolean originAcceptsTransfers() { return originAcceptsTransfers; }

  public static final AttributeKey<Boolean> FINISHED = AttributeKey.valueOf("sonar.extended.finished");

  public static TransferTarget select(boolean useHandshake, boolean useOriginalPort, String handshakeHost,
                                      Integer handshakePort, String configuredHost, int configuredPort) {
    String host = clean(useHandshake ? handshakeHost : configuredHost);
    boolean usingOriginal = useHandshake && host != null;
    if (host == null && useHandshake) host = clean(configuredHost);
    int port = usingOriginal && useOriginalPort && handshakePort != null && validPort(handshakePort)
      ? handshakePort : configuredPort;
    return host == null || !validPort(port) ? null : new TransferTarget(host, port);
  }

  private static boolean validPort(int port) {
    return port >= 1 && port <= 65535;
  }

  private static String clean(String value) {
    if (value == null) return null;
    // Do not pass Forge/proxy handshake suffixes to the native transfer packet.
    int n = value.indexOf('\0');
    if (n >= 0) value = value.substring(0, n);
    value = value.trim();
    if (value.isEmpty() || value.length() > 255) return null;
    if (value.startsWith("[") && value.endsWith("]")) value = value.substring(1, value.length() - 1);
    // DNS names / IPv4 / IPv6 only; arbitrary query properties are not used in 1.21.11.
    if (!value.matches("[A-Za-z0-9._:-]+")) return null;
    if (value.indexOf(':') >= 0 && value.indexOf(':') == value.lastIndexOf(':')) return null;
    return value;
  }
}
