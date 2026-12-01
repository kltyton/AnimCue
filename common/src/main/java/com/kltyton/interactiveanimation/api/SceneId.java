package com.kltyton.interactiveanimation.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import java.util.Objects;

/** The full resource path and the animation key within it (C07 Codec-ready). */
public record SceneId(String file, String animation) {
    /** Vanilla DataFixerUpper {@link Codec} encoding/decoding {@code "namespace:path.json#animation"}. */
    public static final Codec<SceneId> CODEC = Codec.STRING.comapFlatMap(
            SceneId::tryParse,
            SceneId::toString);

    public SceneId {
        Objects.requireNonNull(file, "file");
        if (animation == null || animation.isBlank()) throw new IllegalArgumentException("Missing animation name");
        if (!file.matches("[a-z0-9_.-]+:[a-z0-9_./-]+[.]json")) throw new IllegalArgumentException("Expected an animation JSON: " + file);
    }

    /** Parses {@code "namespace:path.json#animation"} into a {@link SceneId}. */
    public static SceneId parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Blank SceneId");
        }
        int hash = raw.indexOf('#');
        if (hash <= 0 || hash >= raw.length() - 1) {
            throw new IllegalArgumentException("Expected SceneId formatted as 'namespace:path.json#animation': " + raw);
        }
        return new SceneId(raw.substring(0, hash), raw.substring(hash + 1));
    }

    /** Codec helper returning a {@link DataResult}. */
    public static DataResult<SceneId> tryParse(String raw) {
        try {
            return DataResult.success(parse(raw));
        } catch (IllegalArgumentException error) {
            return DataResult.error(error::getMessage);
        }
    }

    /** Returns the resource namespace portion of {@link #file()}. */
    public String namespace() {
        int colon = file.indexOf(':');
        return colon > 0 ? file.substring(0, colon) : "minecraft";
    }

    /** Returns the resource path portion of {@link #file()}. */
    public String path() {
        int colon = file.indexOf(':');
        return colon > 0 ? file.substring(colon + 1) : file;
    }

    @Override
    public String toString() {
        return file + "#" + animation;
    }
}
