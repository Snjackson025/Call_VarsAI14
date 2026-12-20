package com.snjackson.callvars;

import java.util.Locale;

/** v4.9.19: the animation / cinema style encyclopedia. Each style carries a high-level art-direction suffix for text-to-image. */
final class AnimationStyles {
    private AnimationStyles() {}

    static final class Style {
        final String id, name, keywords, suffix;
        final int[] colors;
        Style(String id, String name, String keywords, String suffix, int c1, int c2) {
            this.id = id; this.name = name; this.keywords = keywords; this.suffix = suffix; this.colors = new int[]{c1, c2};
        }
    }

    static final Style[] ALL = {
        new Style("donghua", "Chinese Animation (Donghua / Guoman)", "chinese|donghua|guoman|xianxia|wuxia|cultivation",
            "Chinese donghua animation style, xianxia cultivation energy swirling, flowing silk robes, volumetric mist over jagged peaks, ornate ancient architecture, "
            + "cinematic Bilibili donghua look, Unreal Engine 5 quality rendering, dramatic rim light, rich jade and gold palette, ultra detailed, 8k", 0xFF1B4D5C, 0xFFD4A437),
        new Style("yinyang", "Yin / Yang & Ink-Wash (Shuimo) Martial Arts", "yin|yang|ink|shuimo|sumi|brush|martial",
            "yin and yang ink-wash shuimo martial arts painting, dramatic black and white sumi-e balance, flowing calligraphy brush strokes, swirling chi energy, "
            + "negative space composition, subtle crimson and gold accents, rice paper texture, museum quality", 0xFFF2EFE6, 0xFF111111),
        new Style("blackcomics", "Black Comics / Afrofuturism", "black comics|afrofutur|afro|black hero|comic book hero|spider-verse|spider verse",
            "bold hand-inked graphic novel comic art, rich deep skin tones, dramatic rim lighting, Spider-Verse halftone dots and kinetic action lines, "
            + "vibrant urban Afrofuturist aesthetics, powerful heroic composition, crisp linework, high contrast", 0xFF3B0A57, 0xFFE8A317),
        new Style("anime", "Japanese Anime (Shonen / Cinematic)", "anime|shonen|manga|ghibli|shinkai|japanese",
            "Japanese cinematic anime, Makoto Shinkai sky lighting, cel-shaded dynamic action framing, crisp anime linework, vivid skies, detailed background art, film still", 0xFF1E6FD9, 0xFFF7B7D2),
        new Style("stylized3d", "3D Stylized Character (Pixar / Streetwear Chibi)", "3d|pixar|chibi|streetwear|octane|toy",
            "glossy 3D stylized character render, Octane render, detailed designer streetwear, studio bokeh lighting, soft subsurface scattering, Pixar-quality, crisp, 8k", 0xFF2B2B33, 0xFF8E8E99),
        new Style("darkluxury", "Dark Luxury / Cinematic Streetwear", "dark luxury|luxury|streetwear cinema|moody|fashion",
            "dark luxury cinematic streetwear editorial, moody rain-slick night reflections, anamorphic lens flare, high-contrast automotive and fashion lighting, deep blacks, premium", 0xFF0A0A0A, 0xFF5A1A1A),
        new Style("photoreal", "Photorealistic 8K IMAX Cinema", "photoreal|realistic|imax|cinema|film|real",
            "photorealistic 8K IMAX cinema still, 35mm film grain, golden-hour natural lighting, shallow depth of field, natural skin texture, cinematic color grade", 0xFF8A5A2B, 0xFFF2C879),
        new Style("noir", "Comic Book Noir", "noir|detective|sin city", "comic book noir, heavy black shadows, stark chiaroscuro ink, venetian blind light, limited palette with one accent color", 0xFF151515, 0xFFB0B0B0),
        new Style("cartoon90s", "90s Saturday Morning Cartoon", "90s|saturday morning|cartoon|retro cartoon", "1990s Saturday morning cartoon style, bold outlines, flat saturated colors, hand-painted backgrounds, playful expressions", 0xFFFF7A00, 0xFF23C4D9),
        new Style("claymation", "Stop-Motion / Claymation", "stop motion|stop-motion|clay|claymation|puppet", "stop-motion claymation, handmade plasticine texture, visible fingerprints, miniature set lighting, tactile, Aardman-like charm", 0xFF7A4B2A, 0xFFE0B070),
        new Style("cyberpunk", "Cyberpunk Neon Anime", "cyberpunk|neon|futuristic|sci-fi|scifi", "cyberpunk neon anime, rain-soaked megacity, holographic signs, magenta and cyan neon glow, reflective streets, cinematic wide shot", 0xFF12002B, 0xFFFF2BD6),
        new Style("oilpaint", "Fantasy Oil Painting", "oil|painting|fantasy|renaissance", "fantasy oil painting, rich impasto brushwork, dramatic chiaroscuro, luminous fantasy atmosphere, classical composition", 0xFF2E3B1F, 0xFFC9A24A),
        new Style("watercolor", "Watercolor Storybook", "watercolor|storybook|children", "watercolor storybook illustration, soft bleeding washes, delicate ink outlines, warm paper texture, gentle light", 0xFFBFE3F2, 0xFFF6D6A8),
        new Style("synthwave", "Retro Pixel / Synthwave", "pixel|synthwave|retro|8-bit|8 bit|vaporwave", "retro pixel art synthwave, 16-bit pixels, neon grid horizon, purple and pink sunset, chrome lettering glow, crisp pixels", 0xFF2A0A4A, 0xFFFF6EC7),
    };

    static Style byId(String id) {
        if (id == null) return null;
        for (Style s : ALL) if (s.id.equalsIgnoreCase(id) || s.name.equalsIgnoreCase(id)) return s;
        return null;
    }

    static String[] names() {
        String[] n = new String[ALL.length];
        for (int i = 0; i < ALL.length; i++) n[i] = ALL[i].name;
        return n;
    }

    /** Best style named in a chat/voice description, or null when none is mentioned. Longer keyword phrases win. */
    static Style match(String text) {
        if (text == null) return null;
        String t = " " + text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\\- ]+", " ").replaceAll("\\s+", " ") + " ";
        Style best = null; int bestLen = 0;
        for (Style s : ALL) for (String k : s.keywords.split("\\|")) {
            if (t.contains(" " + k) && k.length() > bestLen) { best = s; bestLen = k.length(); }
        }
        return best;
    }

    /** Adds the style's art direction unless it is already there. */
    static String apply(String prompt, Style s) {
        String p = prompt == null ? "" : prompt.trim();
        if (s == null) return p + ", highly detailed, professional composition, cinematic lighting, sharp focus, 8k";
        return p + ". Art direction: " + s.suffix;
    }

    static String catalogForPrompt() {
        StringBuilder sb = new StringBuilder();
        for (Style s : ALL) sb.append(s.id).append(" (").append(s.name).append("); ");
        return sb.toString();
    }
}
