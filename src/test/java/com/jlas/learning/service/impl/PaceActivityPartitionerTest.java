package com.jlas.learning.service.impl;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.learning.entity.LearningActivityMember;
import com.jlas.learning.entity.UserLearningPathItem;
import com.jlas.learning.enums.LearningActivityType;
import com.jlas.learning.enums.LearningMemberType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.*;

class PaceActivityPartitionerTest {
    @Test void leavesAnActivityThatAlreadyFitsIntact() {
        var activity = activity(LearningActivityType.READING, 8);
        assertThat(PaceActivityPartitioner.partition(activity, List.of(), 8))
                .containsExactly(new PaceActivityPartitioner.Part(List.of(), 8));
    }

    @Test void splitsValidMembersIntoBalancedPartsWithoutMutatingThem() {
        var activity = activity(LearningActivityType.VOCABULARY, 20);
        var members = LongStream.rangeClosed(1, 8).mapToObj(id -> member(id, LearningMemberType.VOCABULARY_ENTRY)).toList();
        var parts = PaceActivityPartitioner.partition(activity, members, 7);
        assertThat(parts).hasSize(4);
        assertThat(parts).allSatisfy(part -> {
            assertThat(part.members()).hasSize(2);
            assertThat(part.minutes()).isLessThanOrEqualTo(7);
        });
        assertThat(parts.stream().flatMap(part -> part.members().stream()).toList()).containsExactlyElementsOf(members);
        assertThat(activity.getEstimatedMinutes()).isEqualTo(20);
    }

    @Test void refusesUnsafeSplitsAndInvalidMembership() {
        assertBlocked(activity(LearningActivityType.READING, 20), List.of(member(1, LearningMemberType.COMPREHENSION_QUESTION)), 7);
        assertBlocked(activity(LearningActivityType.KANJI, 0), List.of(), 7);
        assertBlocked(activity(LearningActivityType.KANJI, 20), List.of(), 7);
        assertBlocked(activity(LearningActivityType.VOCABULARY, 20), List.of(member(1, LearningMemberType.KANJI)), 7);
        assertBlocked(activity(LearningActivityType.VOCABULARY, 20), List.of(member(1, LearningMemberType.VOCABULARY_ENTRY), member(1, LearningMemberType.VOCABULARY_ENTRY)), 7);
        assertBlocked(activity(LearningActivityType.VOCABULARY, 20), List.of(member(1, LearningMemberType.VOCABULARY_ENTRY)), 7);
    }

    private static void assertBlocked(UserLearningPathItem activity, List<LearningActivityMember> members, int budget) {
        assertThatThrownBy(() -> PaceActivityPartitioner.partition(activity, members, budget))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.BLOCKED_CONTENT));
    }

    private static UserLearningPathItem activity(LearningActivityType type, int minutes) {
        return UserLearningPathItem.builder().activityType(type).estimatedMinutes(minutes).build();
    }

    private static LearningActivityMember member(long id, LearningMemberType type) {
        return LearningActivityMember.builder().memberType(type).canonicalId(id).sourceRevision("rev").build();
    }
}
