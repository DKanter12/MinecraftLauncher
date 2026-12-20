package org.example.launcher.application.cover;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;

import org.example.launcher.domain.model.ModLoaderType;
import org.example.launcher.domain.model.ModdedProfile;

class BuildCoverSelectorTest {

    @Test
    void vanillaVersionsMatchTheirMinecraftUpdates() {
        assertEquals("misty-jungle",
                BuildCoverSelector.vanillaCovers("1.19.4").get(0));
        assertEquals("sakura-summit",
                BuildCoverSelector.vanillaCovers("1.20.1").get(0));
        assertEquals("crimson-forest",
                BuildCoverSelector.vanillaCovers("1.16.5").get(0));
        assertEquals("ocean-sunset",
                BuildCoverSelector.vanillaCovers("1.13.2").get(0));
        assertEquals("terraced-meadow",
                BuildCoverSelector.vanillaCovers("1.21.4").get(0));
        assertEquals("golden-valley",
                BuildCoverSelector.vanillaCovers("1.21.5").get(0));
        assertEquals("cavern-falls",
                BuildCoverSelector.vanillaCovers("1.21").get(0));
        assertEquals("mesa-canyon",
                BuildCoverSelector.vanillaCovers("1.21.9").get(0));
        assertEquals("golden-valley",
                BuildCoverSelector.vanillaCovers("1.15.2").get(0));
        assertEquals("sunlit-village",
                BuildCoverSelector.vanillaCovers("1.14.4").get(0));
        assertEquals("aurora-night",
                BuildCoverSelector.vanillaCovers("1.10.2").get(0));
        assertEquals("mesa-canyon",
                BuildCoverSelector.vanillaCovers("1.5.2").get(0));
        assertEquals("firefly-forest",
                BuildCoverSelector.vanillaCovers("1.4.7").get(0));
        assertEquals("sunlit-valley",
                BuildCoverSelector.vanillaCovers("unknown").get(0));
    }

    @Test
    void vanillaPoolsNeverContainCoversFromFutureUpdates() {
        for (String version : List.of("1.4.7", "1.5.2", "1.8.9", "1.10.2",
                "1.12.2", "1.13.2", "1.14.4", "1.15.2", "1.16.5",
                "1.17.1", "1.18.2", "1.19.4", "1.20.1", "1.21",
                "1.21.4", "1.21.5", "1.21.9")) {
            for (String id : BuildCoverSelector.vanillaCovers(version)) {
                assertFalse(BuildCoverSelector.isAnachronistic(version, id),
                        version + " -> " + id);
            }
        }
        assertEquals(List.of("crimson-forest"),
                BuildCoverSelector.vanillaCovers("1.16.5"));
        assertTrue(BuildCoverSelector.isAnachronistic("1.16.2",
                "cavern-falls"));
        assertFalse(BuildCoverSelector.isAnachronistic("1.19.2",
                "cavern-falls"));
        assertTrue(BuildCoverSelector.isAnachronistic("1.20.6",
                "rainbow-hills"));
        assertTrue(BuildCoverSelector.isAnachronistic("1.4.0",
                "firefly-forest"));
        assertFalse(BuildCoverSelector.isAnachronistic("1.4.7",
                "firefly-forest"));
        assertTrue(BuildCoverSelector.isAnachronistic("1.9.4",
                "aurora-night"));
        assertTrue(BuildCoverSelector.isAnachronistic("1.13.2",
                "sunlit-village"));
        assertFalse(BuildCoverSelector.isAnachronistic("1.14.4",
                "sunlit-village"));
        assertFalse(BuildCoverSelector.isAnachronistic("26.3",
                "cavern-falls"));
    }

    @Test
    void moddedNameThemesChooseMatchingLandscapes() {
        assertEquals("aurora-night", BuildCoverSelector.preferred(
                "Winter Craft", ModLoaderType.FABRIC, "1.21.4", false)
                .get(0));
        assertEquals("aurora-night", BuildCoverSelector.preferred(
                "Зимняя сборка", ModLoaderType.FABRIC, "1.21.4", false)
                .get(0));
        assertEquals("mesa-canyon", BuildCoverSelector.preferred(
                "Create: Above and Beyond", ModLoaderType.FORGE, "1.20.1",
                false).get(0));
        assertEquals("sky-islands", BuildCoverSelector.preferred(
                "SkyFactory 4", ModLoaderType.FORGE, "1.12.2", false)
                .get(0));
        assertEquals("misty-summit", BuildCoverSelector.preferred(
                "RLCraft", ModLoaderType.FORGE, "1.12.2", false).get(0));
        assertEquals("crimson-forest", BuildCoverSelector.preferred(
                "Адская сборка", ModLoaderType.NEOFORGE, "1.21.1", false)
                .get(0));
        assertEquals("sakura-summit", BuildCoverSelector.preferred(
                "Вишнёвый сад", ModLoaderType.FABRIC, "1.20.1", false)
                .get(0));
        assertEquals("golden-valley", BuildCoverSelector.preferred(
                "Buzzy Bees", ModLoaderType.FABRIC, "1.15.2", false)
                .get(0));
        assertEquals("sunlit-village", BuildCoverSelector.preferred(
                "Village & Pillage", ModLoaderType.FABRIC, "1.14.4", false)
                .get(0));
        assertEquals("aurora-night", BuildCoverSelector.preferred(
                "Frostburn", ModLoaderType.NEOFORGE, "1.10.2", false)
                .get(0));
        assertEquals("firefly-forest", BuildCoverSelector.preferred(
                "Pretty Scary", ModLoaderType.FABRIC, "1.4.7", false)
                .get(0));
        assertEquals("mesa-canyon", BuildCoverSelector.preferred(
                "Redstone Works", ModLoaderType.FORGE, "1.5.2", false)
                .get(0));
    }

    @Test
    void moddedLoaderThemedReferencesAreAvailable() {
        assertEquals("forge-anvil", BuildCoverSelector.preferred(
                "Forge Smithy", ModLoaderType.FORGE, "1.20.1", false)
                .get(0));
        assertEquals("neoforge-fox", BuildCoverSelector.preferred(
                "NeoForge Fox", ModLoaderType.NEOFORGE, "1.21.1", false)
                .get(0));
        assertEquals("fabric-loom", BuildCoverSelector.preferred(
                "Fabric Loom", ModLoaderType.FABRIC, "1.21.4", false)
                .get(0));
        assertEquals("quilt-patchwork", BuildCoverSelector.preferred(
                "Quilt Patchwork", ModLoaderType.QUILT, "1.21.1", false)
                .get(0));
        assertEquals("modrinth-grove", BuildCoverSelector.preferred(
                "Modrinth Grove", ModLoaderType.MODRINTH, "1.21.1", false)
                .get(0));
    }

    @Test
    void moddedBuildsUseLoaderPoolsWhenNameHasNoTheme() {
        List<String> fabric = BuildCoverSelector.preferred(
                "My Build", ModLoaderType.FABRIC, "1.21.4", false);
        List<String> forge = BuildCoverSelector.preferred(
                "My Build", ModLoaderType.FORGE, "1.20.1", false);
        List<String> neoForge = BuildCoverSelector.preferred(
                "My Build", ModLoaderType.NEOFORGE, "1.21.1", false);
        List<String> quilt = BuildCoverSelector.preferred(
                "My Build", ModLoaderType.QUILT, "1.21.1", false);
        List<String> modrinth = BuildCoverSelector.preferred(
                "My Build", ModLoaderType.MODRINTH, "1.21.1", false);

        for (List<String> pool : List.of(fabric, forge, neoForge, quilt,
                modrinth)) {
            assertTrue(pool.size() >= 16, "Loader pool: " + pool);
            for (String id : pool) {
                assertTrue(BuildCoverCatalog.isLibraryId(id), id);
            }
        }
        assertTrue(fabric.contains("fabric-loom"));
        assertTrue(fabric.contains("sakura-summit"));
        assertFalse(fabric.contains("crimson-forest"));
        assertTrue(forge.contains("forge-anvil"));
        assertTrue(forge.contains("crimson-forest"));
        assertTrue(neoForge.contains("neoforge-fox"));
        assertTrue(neoForge.contains("spruce-forest"));
        assertTrue(quilt.contains("quilt-patchwork"));
        assertTrue(quilt.contains("rainbow-hills"));
        assertTrue(modrinth.contains("modrinth-grove"));
        assertTrue(modrinth.contains("coral-reef"));
        assertFalse(forge.contains("neoforge-fox"));
        assertFalse(fabric.contains("forge-anvil"));
        assertFalse(neoForge.contains("forge-anvil"));
        assertFalse(modrinth.contains("quilt-patchwork"));
    }

    @Test
    void vanillaSelectionIgnoresModNameTheme() {
        List<String> preferred = BuildCoverSelector.preferred(
                "Winter Nether", ModLoaderType.VANILLA, "1.19.4", true);
        assertEquals(BuildCoverSelector.vanillaCovers("1.19.4"), preferred);
    }

    @Test
    void stableServerCoverIsRepeatableAndLogical() {
        String a = BuildCoverSelector.stableId(
                "server-build-1", "Winter Vanilla", ModLoaderType.VANILLA,
                "1.19.4", true);
        String b = BuildCoverSelector.stableId(
                "server-build-1", "Winter Vanilla", ModLoaderType.VANILLA,
                "1.19.4", true);
        assertEquals(a, b);
        assertTrue(BuildCoverSelector.vanillaCovers("1.19.4").contains(a));

        List<String> winter = BuildCoverSelector.preferred(
                "Winter Pack", ModLoaderType.FABRIC, "1.21.4", false);
        String modded = BuildCoverSelector.stableId(
                "server-build-2", "Winter Pack", ModLoaderType.FABRIC,
                "1.21.4", false);
        assertTrue(winter.contains(modded));
        assertEquals(modded, BuildCoverSelector.stableId(
                "server-build-2", "Winter Pack", ModLoaderType.FABRIC,
                "1.21.4", false));
    }

    @Test
    void pickAvoidsNeighborsAndFallsBackWhenPrimaryPoolIsBlocked() {
        ModdedProfile profile = new ModdedProfile(
                "p1", "Vanilla", ModLoaderType.VANILLA, "1.19.4", "1.19.4",
                "1.19.4", "profiles/p1", List.of(), List.of(), 0,
                "2026-01-01T00:00:00Z", null);
        Set<String> forbidden = new HashSet<>(
                BuildCoverSelector.preferred(profile));
        String picked = BuildCoverSelector.pick(profile, Map.of(), forbidden,
                new Random(1L));
        assertFalse(forbidden.contains(picked));
        List<String> fallback = BuildCoverSelector.fallback(profile);
        assertTrue(fallback.contains(picked), picked);

        String unblocked = BuildCoverSelector.stableId(
                "p1", "Vanilla", ModLoaderType.VANILLA, "1.19.4", true);
        List<String> primary = BuildCoverSelector.preferred(profile);
        assertTrue(primary.contains(unblocked));
        assertNotEquals("", BuildCoverCatalog.libraryId(
                BuildCoverCatalog.markerForId(unblocked)));
    }
}
