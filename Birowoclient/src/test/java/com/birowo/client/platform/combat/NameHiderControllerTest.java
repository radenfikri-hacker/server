package com.birowo.client.platform.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

class NameHiderControllerTest {
	@AfterEach
	void disableNameHider() {
		NameHiderController.configure(false, "", "");
	}

	@Test
	void replacesEveryOccurrenceInPlainText() {
		NameHiderController.configure(true, "PlayerName", "Birowo");

		assertEquals("Birowo joined. Birowo: hello",
				NameHiderController.replaceString("PlayerName joined. PlayerName: hello"));
	}

	@Test
	void replacesTheNameInsideRenderedText() {
		NameHiderController.configure(true, "PlayerName", "Birowo");

		assertEquals("Birowo: hello",
				NameHiderController.replaceText(Text.literal("PlayerName: hello")).getString());
	}

	@Test
	void replacesTheNameAcrossOrderedTextStyleRuns() {
		NameHiderController.configure(true, "PlayerName", "Birowo");
		Text original = Text.literal("Player").formatted(Formatting.RED)
				.append(Text.literal("Name joined"));
		OrderedText replaced = NameHiderController.replaceOrderedText(original.asOrderedText());
		StringBuilder rendered = new StringBuilder();
		replaced.accept((index, style, codePoint) -> {
			rendered.appendCodePoint(codePoint);
			return true;
		});

		assertEquals("Birowo joined", rendered.toString());
	}

	@Test
	void keepsTextUnchangedWhenDisabled() {
		NameHiderController.configure(false, "PlayerName", "Birowo");

		assertEquals("PlayerName", NameHiderController.replaceString("PlayerName"));
	}

	@Test
	void replaceAllCanBeDisabledWithoutChangingTheLocalDisplayName() {
		NameHiderController.configure(true, "PlayerName", "MyName", false);

		assertEquals("PlayerName joined", NameHiderController.replaceString("PlayerName joined"));
		assertEquals("PlayerName joined",
				NameHiderController.replaceText(Text.literal("PlayerName joined")).getString());
		assertEquals("MyName joined", NameHiderController
				.replaceLocalDisplayName(Text.literal("PlayerName joined")).getString());
	}

	@Test
	void replaceAllUsesTheConfiguredNameForEveryOccurrence() {
		NameHiderController.configure(true, "PlayerName", "MyName", true);

		assertEquals("MyName joined. MyName: hello",
				NameHiderController.replaceString("PlayerName joined. PlayerName: hello"));
	}
}
