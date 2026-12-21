package com.jlas.game.runtime.airdefense;

import com.jlas.game.runtime.PlayerSeat;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

/** Hành tinh của một người chơi Air Defence. Chỉ sửa khi đang giữ lock của session. */
public class AirDefensePlayer {

    public static final int DEFAULT_HP = 100;

    private final PlayerSeat seat;
    private final Set<String> killedWordIds = new HashSet<>();
    /** Mốc combo đã gửi đòn trong chuỗi combo hiện tại; reset khi combo tụt. */
    private final Set<Integer> usedMilestones = new HashSet<>();

    private int hp = DEFAULT_HP;
    private int maxHp = DEFAULT_HP;
    private long score;
    private int combo;
    private int bestCombo;
    private int wave = 1;
    private int verifiedKills;
    private int rejectedKills;
    private int verifiedCombo;
    private int verifiedBestCombo;
    private int lastReportedKills;
    private int lastReportedHyperBeamKills;
    private int lastBossRepairWaveGranted;
    private int healBudget;
    private int totalHealed;
    private int suspiciousClampCount;
    private int wrongInputs;
    private boolean alive = true;
    private boolean forfeited;
    private Instant finishedAt;

    public AirDefensePlayer(PlayerSeat seat) {
        this.seat = seat;
    }

    public PlayerSeat getSeat() {
        return seat;
    }

    public long getUserId() {
        return seat.userId();
    }

    /** @return false nếu mục tiêu này đã được tính rồi. */
    public boolean markKilled(String wordId) {
        return killedWordIds.add(wordId);
    }

    public void verifiedKill() {
        verifiedKills++;
        verifiedCombo++;
        verifiedBestCombo = Math.max(verifiedBestCombo, verifiedCombo);
    }

    public void rejectedKill() {
        rejectedKills++;
        verifiedCombo = 0;
        usedMilestones.clear();
    }

    public void syncVerifiedCombo(int reportedCombo) {
        if (reportedCombo < verifiedCombo) {
            verifiedCombo = Math.max(0, reportedCombo);
        }
    }

    public void addHealBudget(int amount) {
        if (amount > 0) {
            healBudget = Math.min(maxHp, healBudget + amount);
        }
    }

    public int takeNewKillsSinceLastReport() {
        int delta = Math.max(0, verifiedKills - lastReportedKills);
        lastReportedKills = verifiedKills;
        return delta;
    }

    public void consumeHeal(int amount) {
        if (amount > 0) {
            healBudget = Math.max(0, healBudget - amount);
            totalHealed += amount;
        }
    }

    public void resetHealBudget() {
        healBudget = 0;
    }

    public int getVerifiedCombo() {
        return verifiedCombo;
    }

    public int getVerifiedBestCombo() {
        return verifiedBestCombo;
    }

    public int getHealBudget() {
        return healBudget;
    }

    public int getTotalHealed() {
        return totalHealed;
    }

    public int getLastReportedHyperBeamKills() {
        return lastReportedHyperBeamKills;
    }

    public void setLastReportedHyperBeamKills(int count) {
        this.lastReportedHyperBeamKills = count;
    }

    public int getLastBossRepairWaveGranted() {
        return lastBossRepairWaveGranted;
    }

    public void setLastBossRepairWaveGranted(int wave) {
        this.lastBossRepairWaveGranted = wave;
    }

    public int recordSuspiciousClamp() {
        return ++suspiciousClampCount;
    }

    public int getSuspiciousClampCount() {
        return suspiciousClampCount;
    }

    public void applyReport(int hp, int maxHp, long score, int combo, int bestCombo, int wave, int wrongInputs) {
        if (combo < this.combo) {
            usedMilestones.clear();
        }
        this.maxHp = maxHp;
        this.hp = Math.min(hp, maxHp);
        this.score = score;
        this.combo = combo;
        this.bestCombo = Math.max(this.bestCombo, bestCombo);
        this.wave = wave;
        this.wrongInputs = wrongInputs;
    }

    public boolean useMilestone(int milestone) {
        return usedMilestones.add(milestone);
    }

    public void finish(Instant at, boolean survived) {
        if (finishedAt == null) {
            finishedAt = at;
            alive = survived;
        }
    }

    public boolean isFinished() {
        return finishedAt != null;
    }

    public int getHp() {
        return hp;
    }

    public void setHp(int hp) {
        this.hp = hp;
    }

    public int getMaxHp() {
        return maxHp;
    }

    public long getScore() {
        return score;
    }

    public int getCombo() {
        return combo;
    }

    public int getBestCombo() {
        return bestCombo;
    }

    public int getWave() {
        return wave;
    }

    public int getVerifiedKills() {
        return verifiedKills;
    }

    public int getRejectedKills() {
        return rejectedKills;
    }

    public int getWrongInputs() {
        return wrongInputs;
    }

    public boolean isAlive() {
        return alive;
    }

    public boolean isForfeited() {
        return forfeited;
    }

    public void setForfeited(boolean forfeited) {
        this.forfeited = forfeited;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }
}
