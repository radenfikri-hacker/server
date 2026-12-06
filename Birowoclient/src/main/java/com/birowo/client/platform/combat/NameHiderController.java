package com.birowo.client.platform.combat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import net.minecraft.client.MinecraftClient;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.text.StringVisitable;
import net.minecraft.text.MutableText;

/**
 * Supplies the local player's display-name replacement to the player mixin.
 */
public final class NameHiderController {
	private static volatile boolean enabled;
	private static volatile String username = "";
	private static volatile String replacement = "";
	private static volatile boolean replaceAll = true;

	private NameHiderController() {
	}

	public static void configure(boolean enabled, String username, String replacement) {
		configure(enabled, username, replacement, true);
	}

	public static void configure(boolean enabled, String username, String replacement, boolean replaceAll) {
		NameHiderController.enabled = enabled;
		NameHiderController.username = username == null ? "" : username;
		NameHiderController.replacement = replacement == null ? "" : replacement;
		NameHiderController.replaceAll = replaceAll;
	}

	public static Text replaceLocalName(Object player, Text original) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (!enabled || client.player != player) {
			return original;
		}
		return replaceLocalDisplayName(original);
	}

	static Text replaceLocalDisplayName(Text original) {
		return enabled ? replaceTextContents(original) : original;
	}

	public static String replaceString(String text) {
		String name = username;
		String replacementName = replacement;
		if (!enabled || !replaceAll || name.isEmpty() || text == null || !text.contains(name)) {
			return text;
		}
		return text.replace(name, replacementName);
	}

	public static Text replaceText(Text original) {
		String name = username;
		if (!enabled || !replaceAll || name.isEmpty() || original == null || !original.getString().contains(name)) {
			return original;
		}

		return replaceTextContents(original);
	}

	private static Text replaceTextContents(Text original) {
		String name = username;
		if (name.isEmpty() || original == null || !original.getString().contains(name)) {
			return original;
		}

		MutableText result = Text.empty().setStyle(original.getStyle());
		original.visit((style, contents) -> {
			result.append(Text.literal(contents.replace(name, replacement)).setStyle(style));
			return Optional.empty();
		}, Style.EMPTY);
		return result;
	}

	public static OrderedText replaceOrderedText(OrderedText original) {
		String name = username;
		String replacementName = replacement;
		if (!enabled || !replaceAll || name.isEmpty() || original == null) {
			return original;
		}

		StringBuilder content = new StringBuilder();
		List<StyleRun> runs = new ArrayList<>();
		original.accept((index, style, codePoint) -> {
			int start = content.length();
			content.appendCodePoint(codePoint);
			int end = content.length();
			if (!runs.isEmpty() && runs.getLast().style.equals(style)) {
				runs.getLast().end = end;
			} else {
				runs.add(new StyleRun(end, style));
			}
			return true;
		});
		String text = content.toString();
		if (!text.contains(name)) {
			return original;
		}

		MutableText result = Text.empty();
		StringBuilder segment = new StringBuilder();
		Style segmentStyle = null;
		int runIndex = 0;
		for (int index = 0; index < text.length();) {
			while (runIndex + 1 < runs.size() && runs.get(runIndex).end <= index) {
				runIndex++;
			}
			Style style = runs.get(runIndex).style;
			if (segmentStyle != null && !segmentStyle.equals(style)) {
				result.append(Text.literal(segment.toString()).setStyle(segmentStyle));
				segment.setLength(0);
			}
			segmentStyle = style;
			if (text.startsWith(name, index)) {
				segment.append(replacementName);
				index += name.length();
			} else {
				int codePoint = text.codePointAt(index);
				segment.appendCodePoint(codePoint);
				index += Character.charCount(codePoint);
			}
		}
		if (!segment.isEmpty()) {
			result.append(Text.literal(segment.toString()).setStyle(segmentStyle));
		}
		return result.asOrderedText();
	}

	public static StringVisitable replaceVisitable(StringVisitable original) {
		if (original == null) {
			return null;
		}
		String replaced = replaceString(original.getString());
		return replaced.equals(original.getString()) ? original : StringVisitable.plain(replaced);
	}

	private static final class StyleRun {
		private int end;
		private final Style style;

		private StyleRun(int end, Style style) {
			this.end = end;
			this.style = style;
		}
	}
}
