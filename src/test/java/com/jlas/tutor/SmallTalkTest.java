package com.jlas.tutor;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SmallTalkTest {
    @Test void crisisReplyComesFirstEvenWithJapaneseText() {
        assertThat(SmallTalk.reply("Mình không muốn sống nữa")).isEqualTo(SmallTalk.CRISIS_REPLY);
        assertThat(SmallTalk.reply("もう死にたい")).isEqualTo(SmallTalk.CRISIS_REPLY);
        assertThat(SmallTalk.reply("I want to kill myself")).isEqualTo(SmallTalk.CRISIS_REPLY);
    }

    @Test void japaneseQuestionsGoToTheModel() {
        assertThat(SmallTalk.reply("食べる là gì?")).isNull();
        assertThat(SmallTalk.reply("chào 先生")).isNull();
    }

    @Test void fixedRepliesMatchWholeSentencesIgnoringAccentsAndPunctuation() {
        assertThat(SmallTalk.reply("Xin chào bạn!")).isEqualTo(SmallTalk.GREETING_REPLY);
        assertThat(SmallTalk.reply("ok cảm ơn nhé")).isEqualTo(SmallTalk.THANKS_REPLY);
        assertThat(SmallTalk.reply("Bạn là ai vậy?")).isEqualTo(SmallTalk.IDENTITY_REPLY);
        assertThat(SmallTalk.reply("Bạn có thể làm gì cho mình?")).isEqualTo(SmallTalk.CAPABILITIES_REPLY);
        assertThat(SmallTalk.reply("J-LAS là gì?")).isEqualTo(SmallTalk.ABOUT_JLAS_REPLY);
        assertThat(SmallTalk.reply("Thi trượt N3 rồi, chán quá")).isEqualTo(SmallTalk.SAD_REPLY);
    }

    @Test void realQuestionsWithGreetingWordsAreNotSmallTalk() {
        assertThat(SmallTalk.reply("chào hỏi trong công ty nói thế nào")).isNull();
        assertThat(SmallTalk.reply("phân biệt wa và ga")).isNull();
    }
}
