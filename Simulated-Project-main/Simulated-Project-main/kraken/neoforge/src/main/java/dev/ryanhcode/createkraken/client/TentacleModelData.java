package dev.ryanhcode.createkraken.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import dev.ryanhcode.createkraken.CreateKraken;
import dev.ryanhcode.createkraken.entity.TentacleSimulation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class TentacleModelData {
    private static final Logger LOGGER = LoggerFactory.getLogger(CreateKraken.MOD_ID);
    private static final ResourceLocation MODEL_LOCATION =
            ResourceLocation.fromNamespaceAndPath(CreateKraken.MOD_ID, "models/entity/tentacle.bbmodel");

    public static final ResourceLocation TEXTURE_LOCATION =
            ResourceLocation.fromNamespaceAndPath(CreateKraken.MOD_ID, "entity/tentacle_dynamic");

    private static TentacleModelData cached;
    private static boolean textureRegistered;

    private final List<Segment> segments;
    private final int textureWidth;
    private final int textureHeight;

    private TentacleModelData(final List<Segment> segments, final int textureWidth, final int textureHeight) {
        this.segments = List.copyOf(segments);
        this.textureWidth = textureWidth;
        this.textureHeight = textureHeight;
    }

    public static synchronized TentacleModelData load() {
        if (cached != null) {
            return cached;
        }

        try {
            final Resource resource = Minecraft.getInstance().getResourceManager()
                    .getResource(MODEL_LOCATION)
                    .orElseThrow(() -> new IllegalStateException("Missing " + MODEL_LOCATION));

            try (Reader reader = new InputStreamReader(resource.open(), StandardCharsets.UTF_8)) {
                final JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                final Map<String, JsonObject> groupsByUuid = indexByUuid(root.getAsJsonArray("groups"));
                final Map<String, JsonObject> elementsByUuid = indexByUuid(root.getAsJsonArray("elements"));
                final JsonObject rootNode = root.getAsJsonArray("outliner").get(0).getAsJsonObject();
                final JsonArray segmentNodes = rootNode.getAsJsonArray("children");
                final List<Segment> segments = new ArrayList<>();

                for (final JsonElement segmentElement : segmentNodes) {
                    final JsonObject segmentNode = segmentElement.getAsJsonObject();
                    final String uuid = segmentNode.get("uuid").getAsString();
                    final JsonObject group = groupsByUuid.get(uuid);

                    if (group == null) {
                        throw new IllegalStateException("Missing Blockbench group data for " + uuid);
                    }

                    final String name = group.get("name").getAsString();
                    if (!name.startsWith("segment_")) {
                        continue;
                    }

                    final Vec3 pivot = readVector(group.getAsJsonArray("origin"));
                    final List<Cube> cubes = new ArrayList<>();

                    for (final JsonElement child : segmentNode.getAsJsonArray("children")) {
                        final JsonObject element = elementsByUuid.get(child.getAsString());
                        if (element == null || !"cube".equals(element.get("type").getAsString())) {
                            continue;
                        }

                        cubes.add(readCube(element));
                    }

                    if (cubes.isEmpty()) {
                        throw new IllegalStateException("Blockbench segment has no cubes: " + name);
                    }

                    segments.add(new Segment(name, pivot, List.copyOf(cubes)));
                }

                if (segments.size() != TentacleSimulation.SEGMENT_COUNT) {
                    throw new IllegalStateException(
                            "Expected " + TentacleSimulation.SEGMENT_COUNT + " segments, found " + segments.size()
                    );
                }

                final JsonObject resolution = root.getAsJsonObject("resolution");
                final int textureWidth = resolution.get("width").getAsInt();
                final int textureHeight = resolution.get("height").getAsInt();

                registerEmbeddedTexture(root.getAsJsonArray("textures"));
                cached = new TentacleModelData(segments, textureWidth, textureHeight);

                LOGGER.info("Loaded Blockbench tentacle model: {} segments, {} cubes",
                        segments.size(), segments.stream().mapToInt(segment -> segment.cubes().size()).sum());

                return cached;
            }
        } catch (final Exception exception) {
            throw new IllegalStateException("Could not load the Create: Kraken tentacle model", exception);
        }
    }

    private static Map<String, JsonObject> indexByUuid(final JsonArray array) {
        final Map<String, JsonObject> indexed = new HashMap<>();
        for (final JsonElement element : array) {
            final JsonObject object = element.getAsJsonObject();
            indexed.put(object.get("uuid").getAsString(), object);
        }
        return indexed;
    }

    private static Cube readCube(final JsonObject element) {
        final Vec3 from = readVector(element.getAsJsonArray("from"));
        final Vec3 to = readVector(element.getAsJsonArray("to"));
        final JsonObject faceJson = element.getAsJsonObject("faces");
        final Map<String, Face> faces = new HashMap<>();

        for (final String direction : List.of("north", "east", "south", "west", "up", "down")) {
            final JsonObject face = faceJson.getAsJsonObject(direction);
            if (face == null || face.get("texture").getAsInt() < 0) {
                continue;
            }

            final JsonArray uv = face.getAsJsonArray("uv");
            faces.put(direction, new Face(
                    uv.get(0).getAsFloat(),
                    uv.get(1).getAsFloat(),
                    uv.get(2).getAsFloat(),
                    uv.get(3).getAsFloat()
            ));
        }

        return new Cube(from, to, Map.copyOf(faces));
    }

    private static Vec3 readVector(final JsonArray array) {
        return new Vec3(
                array.get(0).getAsDouble(),
                array.get(1).getAsDouble(),
                array.get(2).getAsDouble()
        );
    }

    private static void registerEmbeddedTexture(final JsonArray textures) throws Exception {
        if (textureRegistered) {
            return;
        }
        if (textures.isEmpty()) {
            throw new IllegalStateException("The Blockbench model has no texture");
        }

        final String source = textures.get(0).getAsJsonObject().get("source").getAsString();
        final int separator = source.indexOf(',');
        if (separator < 0) {
            throw new IllegalStateException("The Blockbench texture is not an embedded data URI");
        }

        final byte[] imageBytes = Base64.getDecoder().decode(source.substring(separator + 1));
        final NativeImage image = NativeImage.read(new ByteArrayInputStream(imageBytes));
        final DynamicTexture texture = new DynamicTexture(image);
        Minecraft.getInstance().getTextureManager().register(TEXTURE_LOCATION, texture);
        textureRegistered = true;
    }

    public List<Segment> segments() {
        return this.segments;
    }

    public int textureWidth() {
        return this.textureWidth;
    }

    public int textureHeight() {
        return this.textureHeight;
    }

    public record Segment(String name, Vec3 pivot, List<Cube> cubes) {
    }

    public record Cube(Vec3 from, Vec3 to, Map<String, Face> faces) {
    }

    public record Face(float u1, float v1, float u2, float v2) {
    }
}
