import java.util.*;
import java.nio.file.*;
import io.netty.buffer.Unpooled;
import xyz.jonesdev.sonar.velocity.extended.ExtendedSettings;
import xyz.jonesdev.sonar.common.verification.TransferTarget;
import xyz.jonesdev.sonar.common.protocol.packets.play.TransferPacket;
import xyz.jonesdev.sonar.common.util.ProtocolUtil;
import xyz.jonesdev.sonar.api.antibot.protocol.ProtocolVersion;

public class ExtendedTests {
  static int checks;
  static void check(boolean value, String message) {
    if (!value) throw new AssertionError(message);
    checks++;
  }
  static Properties p(String... kv) {
    Properties p = new Properties(); for (int i=0;i<kv.length;i+=2) p.setProperty(kv[i],kv[i+1]); return p;
  }
  public static void main(String[] args) throws Exception {
    var s=ExtendedSettings.parse(p("route.default","missing,lobby",
      "route.host.PLAY.example.org.","survival,lobby"), List.of("Alice","bOB","Alice"));
    check(s.names().size()==2,"duplicate");
    check(s.bypass("aLiCe",true),"case-insensitive whitelist");
    check(s.bypass("Bob",true),"second name");
    check(!s.bypass("Alicex",true),"exact names");
    check(!s.bypass(null,true),"null");
    check(!s.bypass("Alice",false),"offline secure default");
    check(!ExtendedSettings.parse(p("whitelist.enabled","false"),List.of("Alice")).bypass("Alice",true),"disabled");
    check(ExtendedSettings.parse(p("whitelist.allow-offline-mode","true"),List.of("Alice")).bypass("Alice",false),"explicit offline");
    check(s.backends("play.example.org").equals(List.of("survival","lobby")),"host route");
    check(s.backends("elsewhere").equals(List.of("missing","lobby")),"default route");
    check(s.backends(null).equals(s.defaultBackends()),"no virtual host");
    check(ExtendedSettings.parse(p(),List.of()).backends("host").isEmpty(),"native default");
    try { ExtendedSettings.parse(p("whitelist.enabled","invalid"),List.of());throw new AssertionError(); } catch(IllegalArgumentException ex) {checks++;}
    try { ExtendedSettings.parse(p(),List.of("Alice!"));throw new AssertionError(); } catch(IllegalArgumentException ex) {checks++;}
    Path dir=Files.createTempDirectory("sonar-ext-test");
    var fresh=ExtendedSettings.load(dir.resolve("extended.properties"));
    check(fresh.names().isEmpty(),"fresh whitelist empty");
    check(Files.isRegularFile(dir.resolve("extended.properties")),"defaults created");
    Path yaml=dir.resolve("whitelist.yml");
    check(Files.isRegularFile(yaml),"separate YAML file created");
    check(Files.readString(yaml).contains("names: []"),"valid default YAML");
    check(!Files.readString(dir.resolve("extended.properties")).contains("whitelist.names="),"legacy list absent from fresh properties");
    Files.writeString(yaml,"names:\n  - NewNick # comment\n  - 123\n  - On\n");
    var loaded=ExtendedSettings.load(dir.resolve("extended.properties"));
    check(loaded.bypass("newnick",true),"YAML updates names");
    check(loaded.bypass("123",true)&&loaded.bypass("On",true),"literal scalar names");
    Files.writeString(dir.resolve("extended.properties"),"whitelist.names=OldNick\n");
    check(!ExtendedSettings.load(dir.resolve("extended.properties")).bypass("OldNick",true),"existing YAML authoritative");
    Files.writeString(yaml,"names: []\n");
    check(ExtendedSettings.load(dir.resolve("extended.properties")).names().isEmpty(),"empty YAML stays empty");
    Files.delete(yaml);
    check(ExtendedSettings.load(dir.resolve("extended.properties")).names().isEmpty(),"deleting YAML does not resurrect old names");
    Path legacyDir=Files.createTempDirectory("sonar-ext-legacy");
    Path legacyProps=legacyDir.resolve("extended.properties");
    Files.writeString(legacyProps,"whitelist.names=OldNick,SecondNick\n");
    check(ExtendedSettings.load(legacyProps).bypass("OldNick",true),"migrate legacy nick once");
    check(Files.readString(legacyDir.resolve("whitelist.yml")).contains("'OldNick'"),"migration persisted");
    Files.delete(legacyDir.resolve("whitelist.yml"));
    check(ExtendedSettings.load(legacyProps).names().isEmpty(),"legacy not reimported after deletion");
    for(String invalid : List.of("names: Alice", "names: [Alice!]", "names: [Alice]\nnames: [Bob]", "names: [[Alice]]", "names: [!!java.lang.String Alice]\n---\nnames: []")) {
      Files.writeString(yaml,invalid);
      try { ExtendedSettings.load(dir.resolve("extended.properties"));throw new AssertionError("invalid YAML accepted: "+invalid); }
      catch(IllegalArgumentException | org.simpleyaml.configuration.implementation.snakeyaml.lib.error.YAMLException ex) {checks++;}
    }
    var t=TransferTarget.select(true,true,"play.example.org",25577,"fallback.example.org",25565);
    check(t.port()==25577 && t.host().equals("play.example.org"),"original handshake port");
    check(TransferTarget.select(true,false,"play.example.org",25577,"fallback.example.org",25565).port()==25565,"fixed port");
    check(TransferTarget.select(false,true,"play.example.org",25577,"fallback.example.org",25565).host().equals("fallback.example.org"),"fixed public host");
    check(TransferTarget.select(true,true,"play.example.org\0FML\0",25577,"fallback.example.org",25565).host().equals("play.example.org"),"strip forge suffix");
    check(TransferTarget.select(true,true,"",25577,"fallback.example.org",25565).port()==25565,"fallback endpoint");
    check(TransferTarget.select(false,false,null,null,"host",0)==null,"invalid port");
    check(TransferTarget.select(false,false,null,null,"http://host",25565)==null,"invalid scheme");
    check(TransferTarget.select(true,true,"[::1]",25577,"fallback.example.org",25565).host().equals("::1"),"IPv6");
    var buf=Unpooled.buffer();
    try {
      check(ProtocolVersion.MINECRAFT_1_21_11.getProtocol()==774,"protocol ID");
      new TransferPacket(t.host(),t.port()).encode(buf,ProtocolVersion.MINECRAFT_1_21_11);
      check(ProtocolUtil.readString(buf,255).equals("play.example.org"),"wire host");
      check(ProtocolUtil.readVarInt(buf)==25577,"wire port");
      check(!buf.isReadable(),"exact wire length");
    } finally {buf.release();}
    System.out.println("PASS "+checks+" settings, routing, security defaults and 1.21.11 transfer packet assertions");
  }
}
