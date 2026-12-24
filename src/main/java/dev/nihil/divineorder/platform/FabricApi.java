package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.platform.ModSurvey.Mod;
import java.io.IOException;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/**
 * The one distributed file of Fabric API that NDO verified, and the modules inside it. These modules need no line of the
 * owner, but only as the files that were verified and only from that file: the id, the version and the content must all
 * be right, the verified Fabric API must be installed, and it must be the mod that holds the module. A mod is not trusted
 * for being packed inside Fabric API or for its name, and a copy of a module held by another mod is not its module.
 */
final class FabricApi {
    private FabricApi() {}
    static final String FILE = "fabric-api@0.116.19+1.21.1";
    /** Each file as "id@version" with its SHA-256. A unit test compares the list with the file that people download. */
    static final Map<String, String> FILES = files("""
        fabric-api@0.116.19+1.21.1 45eaea339da225d036151f1781566fd57359679f565e4677e040e448617db86d
        fabric-api-base@0.4.42+6573ed8c19 1545568e9d0cc22df4e9e37938e69cac5690bfaf8120e05b44d9f3b0e2efb800
        fabric-api-lookup-api-v1@1.6.72+7b3d111d19 b2ed71f12c0d1893d92a964e21340bb5e5ff0e2bbf9e2745090987df2df10724
        fabric-biome-api-v1@13.0.31+d527f9fd19 91a36cf1765e545426360a9cb1aabc47e2113bc1e1e1a920691411ca1a4f14a5
        fabric-block-api-v1@1.1.0+0bc3503219 6965a3e784d0d84ffea2e29d652ec09bf5606596fe3c024d2c6c0288b27a314b
        fabric-block-view-api-v2@1.0.11+ebb2264e19 c31a77cdf11cb9ec6faa48b7316afaeae52c7ee776e3eec37491e896fd7f0a1c
        fabric-blockrenderlayer-v1@1.1.52+0af3f5a719 2ff5f6277d2e56181f8a4b7befc4fd6bd8e84630a56e927ed4691e4ccbdd563b
        fabric-client-tags-api-v1@1.2.1+1eb36c0719 f257e41651cdbec6874cde867ed3cb8ade575cdca6c0d33e09148bf02ef04675
        fabric-command-api-v1@1.2.49+f71b366f19 44240ae8ea32bf1eeb209e32a5cfda8e57f3c6d04fb7ddbc0a987f357a84143d
        fabric-command-api-v2@2.2.28+6ced4dd919 a71ecc63399e3ece7663a39a976dc46daacaabb43995ace6170c590b1f01f5be
        fabric-commands-v0@0.2.66+df3654b319 412494fdd1af4ab64ab2dc8f27c6256ba536294907eb7c042acb2e75a4900659
        fabric-content-registries-v0@8.0.20+b559734419 ffb22521d84ad8ec383866f7e513b901b0c22731e2c277202ee225864dee4c92
        fabric-convention-tags-v1@2.1.7+7f945d5b19 823116cb110840d7722d5b44e5f5147219bcf210ce75f25b99b29eb8074548b0
        fabric-convention-tags-v2@2.12.0+c3656daa19 a9d963cdeb80497e33887934aae0f35a31c1d6f1e1d92ce29decb80d26888423
        fabric-crash-report-info-v1@0.2.29+0af3f5a719 f210c6cca610181295a3238afdf1f66e0dfcd77d02013c39a629d6526c31801a
        fabric-data-attachment-api-v1@1.4.8+5b36e0f719 be82f39308c882c8ba66944d20d55aac94807552a88e7d6794bb226b2c40d0f2
        fabric-data-generation-api-v1@20.3.2+7439032a19 734ffe032fef1e64be6a0b13a459e5e62a08019e125f48a1fd264ab18800ab20
        fabric-dimensions-v1@4.0.1+65213ef819 a12cf961810ae176ccdddbda816a7761bd538d23d677c6c806bb63adadecaa59
        fabric-entity-events-v1@1.8.0+2b27e0a419 b024fe776d38c23517064dcfda1694737cac89ce710413f1f05a17aeff84370c
        fabric-events-interaction-v0@0.7.14+ba9dae0619 0c1d9c2a195f71d4afa9f7095f74d44131cdd0aa504ca21c12b5270c7751920a
        fabric-game-rule-api-v1@1.0.53+6ced4dd919 a0b24cd138ea247f32aeb269c2d8ba8052610dcb8059546339812d75b93b1de5
        fabric-item-api-v1@11.3.1+467044f319 ba926dd2fedff7d2916e6f69f9c917cccebb6e8dd37cc0df8d07b0caf3ac7f7b
        fabric-item-group-api-v1@4.1.8+def88e3a19 1496bc6fddcf75f1ce1e491f4c635fd4514746ee76b89a35631f0cef82ba8cc1
        fabric-key-binding-api-v1@1.0.47+0af3f5a719 5218ac2c932f58580b2c849814c8b4512398ae8a439efa128e4e5cd19096c465
        fabric-keybindings-v0@0.2.45+df3654b319 829780893efdfa3e118c4bc2167fae3774d1bbb504f1ac6f67723dc635f7b846
        fabric-lifecycle-events-v1@2.6.0+0865547519 e08712317c3040d5f7d6fe094a15a23df670947d9386b511f9ed9fdffc9b6704
        fabric-loot-api-v2@3.0.16+3f89f5a519 b0087434358ac3bade262678fd3961aa95ea4267c0b51e3580f370634c71c3c5
        fabric-loot-api-v3@1.0.4+3f89f5a519 8b02d605056b3842e63394325bbb841e1404c67c7e0e18e1e90644fad7d685fd
        fabric-message-api-v1@6.0.14+8aaf3aca19 a57f3d81271c771c7ffb3446341f0e449c3df1946524c8ecda8f09532b2faf2b
        fabric-model-loading-api-v1@2.1.0+b4d813fc19 2d26ecf5ab063f5e6f5976423e7fa75ede4a39fe2dcc799e7fa9799c81abce04
        fabric-networking-api-v1@4.3.1+d30f6a7919 7410eed3540128ed24fe9b608c3e75a689a3481f14141d5ab69b70879100c1f2
        fabric-object-builder-api-v1@15.2.2+40875a9319 ee0badce509ece388b40c3fdd030dd201dde0ca1c03e22eb80134143f30225d6
        fabric-particles-v1@4.0.2+6573ed8c19 dd4f600d682c4b7ff35c392ea1bbe89de174264f35f6332980e3224e8c361ac4
        fabric-recipe-api-v1@5.0.16+2475392c19 84ef09335cda157e4a9a2ac7d139b2453584a3b09f8f556ba92f8fd53fac849e
        fabric-registry-sync-v0@5.3.2+e3eddc2119 bb21c64fb922e2f40be4addbd55d3f5d223b50fc43460e5ccded11eb20c981fe
        fabric-renderer-api-v1@3.4.1+b4d813fc19 075e8586b61951b6cd1cf572badb235cd31442449f3bdc4aa0e25cd4a40b6a61
        fabric-renderer-indigo@1.7.1+c705a49c19 51fe52b9774d75e9e572409e3b8b72e8deda5e581144c774aef0d5e3a6c7309a
        fabric-renderer-registries-v1@3.2.71+df3654b319 43eca7c4f56b9e067047d1aa7f6297fc1fda19fd174f11fc583407f7710492d2
        fabric-rendering-data-attachment-v1@0.3.49+73761d2e19 babffd6b3260047e333b151d66fb4bfdba753693a55d9a57a46bfe5b8550c4a2
        fabric-rendering-fluids-v1@3.1.6+1daea21519 37ff490a78340f738ea491ccf991c73d71963d4883df9fa931c980cf64ef665f
        fabric-rendering-v0@1.1.74+df3654b319 80f11d5af70eb906656cf0aec9e1d1ffdc84277cc1ea010822c32e4f7523c9c6
        fabric-rendering-v1@5.2.1+f44c2eea19 eeed68c3a13a9ef7408d94c06fcd9a2f9dee6d7d6d1fcfc698f40aca81da0378
        fabric-resource-conditions-api-v1@4.4.0+7439032a19 8b72171cadcf75e5ac85f9e8ef4fe35dc4366d1580056cb4796c3888b50cf74a
        fabric-resource-loader-v0@1.3.2+c57a902519 87fead33ca597870ee06df62a69261e1f680cc8cc8e111160dc79e0761f006ac
        fabric-screen-api-v1@2.0.26+639b4c0719 d8cff838d351865faa27c7b6896f9291453f926014bd98595a76035b9e382ed3
        fabric-screen-handler-api-v1@1.3.91+b559734419 cd90d9b73979dbc59e1c24ed4b140b82dfe84adb639d2bfbbb45480f61d3dd45
        fabric-sound-api-v1@1.0.23+6573ed8c19 408ed353299694232c965077336964236187be9ab6bffc126a82f4c8149711fa
        fabric-tag-api-v1@1.3.1+1eb36c0719 8cc0a8ef268f951d3f2b05258d2b1817f786a0816635e3de351362f3eeb5845b
        fabric-transfer-api-v1@5.4.5+9eaf054019 9753f16e2021dfb288da889d5c31f57b18baed9e1939ea4c3c7515e29814b4b3
        fabric-transitive-access-wideners-v1@6.2.0+45b9699719 26c8a85f491b985a1d46ce8dec6703b4db2611d02ba2d01463131ae138935dff""");

    private static Map<String, String> files(String text) {
        var files = new TreeMap<String, String>();
        for (var line : text.strip().split("\\n")) { var words = line.strip().split(" "); files.put(words[0], words[1]); }
        return Collections.unmodifiableMap(files);
    }
    static boolean unchanged(Mod mod) { return mod.content().equals(FILES.get(mod.at())); }
    /** Whether this is the distributed file itself, installed by itself. Without it no module comes from there. */
    static boolean distributed(Mod mod) { return mod.at().equals(FILE) && mod.container() == null && unchanged(mod); }
    /**
     * Whether this mod comes from where the verified file has it: the file itself installed by itself, and each of its
     * modules held by that file. The name of the container alone proves nothing; {@link #distributed(Mod)} checks the
     * file that stands behind the name wherever the verdict depends on it.
     */
    static boolean expectedOrigin(Mod mod) {
        return mod.at().equals(FILE) ? mod.container() == null : FILE.equals(mod.container());
    }
    /**
     * The SHA-256 of the file that the game uses. A nested file is unpacked first, and Fabric Loader keeps an earlier
     * copy of the same size, so the entry inside the outer file would not prove what runs.
     * @param roots of the mod as the loader opened it
     * @return nothing for a folder or for several places, which are not the distributed file, or when it cannot be read
     */
    static String content(List<Path> roots) {
        if (roots.size() != 1 || roots.getFirst().getFileSystem() == FileSystems.getDefault()) return "";
        // The file system of a JAR goes by the path of that JAR.
        try { return sha256(Files.readAllBytes(Path.of(roots.getFirst().getFileSystem().toString()))); }
        catch (IOException | InvalidPathException unreadable) { return ""; }
    }
    static String sha256(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
