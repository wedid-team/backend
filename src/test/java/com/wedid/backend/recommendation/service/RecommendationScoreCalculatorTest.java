package com.wedid.backend.recommendation.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RecommendationScoreCalculatorTest {

    private final RecommendationScoreCalculator calculator =
            new RecommendationScoreCalculator();

    // ==================================================
    // 1. 예산 적합도 (최대 50점)
    // ==================================================

    @Test
    void fullyAffordableBudgetShouldReturn50() {
        double score = calculator.calculateBudgetScore(
                20_000_000L, 28_000_000L, 30_000_000L
        );

        assertEquals(50.0, score, 0.0001);
    }

    @Test
    void partiallyAffordableBudgetShouldReturn37Point5() {
        double score = calculator.calculateBudgetScore(
                25_000_000L, 35_000_000L, 30_000_000L
        );

        assertEquals(37.5, score, 0.0001);
    }

    @Test
    void overBudgetShouldReturn15() {
        double score = calculator.calculateBudgetScore(
                33_000_000L, 38_000_000L, 30_000_000L
        );

        assertEquals(15.0, score, 0.0001);
    }

    @Test
    void significantlyOverBudgetShouldReturn0() {
        double score = calculator.calculateBudgetScore(
                40_000_000L, 45_000_000L, 30_000_000L
        );

        assertEquals(0.0, score, 0.0001);
    }

    @Test
    void missingBudgetShouldThrowException() {
        assertThrows(IllegalArgumentException.class, () ->
                calculator.calculateBudgetScore(
                        20_000_000L, 30_000_000L, null
                )
        );
    }

    @Test
    void zeroBudgetShouldThrowException() {
        assertThrows(IllegalArgumentException.class, () ->
                calculator.calculateBudgetScore(
                        20_000_000L, 30_000_000L, 0L
                )
        );
    }

    @Test
    void invalidCostRangeShouldThrowException() {
        assertThrows(IllegalArgumentException.class, () ->
                calculator.calculateBudgetScore(
                        35_000_000L, 25_000_000L, 30_000_000L
                )
        );
    }

    @Test
    void equalMinMaxCostShouldBeHandled() {
        assertEquals(
                50.0,
                calculator.calculateBudgetScore(
                        30_000_000L, 30_000_000L, 30_000_000L
                ),
                0.0001
        );
    }

    // ==================================================
    // 2. 가격 경쟁력 (최대 30점)
    // ==================================================

    @Test
    void cheapestHallShouldReturn30() {
        double score = calculator.calculatePriceScore(
                15_000_000L, 15_000_000L,
                15_000_000.0, 25_000_000.0
        );

        assertEquals(30.0, score, 0.0001);
    }

    @Test
    void middlePricedHallShouldReturn15() {
        double score = calculator.calculatePriceScore(
                20_000_000L, 20_000_000L,
                15_000_000.0, 25_000_000.0
        );

        assertEquals(15.0, score, 0.0001);
    }

    @Test
    void mostExpensiveHallShouldReturn0() {
        double score = calculator.calculatePriceScore(
                25_000_000L, 25_000_000L,
                15_000_000.0, 25_000_000.0
        );

        assertEquals(0.0, score, 0.0001);
    }

    @Test
    void nearlyEqualPricesShouldReturn30() {
        double score = calculator.calculatePriceScore(
                20_000_000L, 20_000_000L,
                20_000_000.0, 20_100_000.0
        );

        assertEquals(30.0, score, 0.0001);
    }

    @Test
    void equalPricesShouldReturn30() {
        double score = calculator.calculatePriceScore(
                20_000_000L, 20_000_000L,
                20_000_000.0, 20_000_000.0
        );

        assertEquals(30.0, score, 0.0001);
    }

    @Test
    void invalidHallPriceRangeShouldThrowException() {
        assertThrows(IllegalArgumentException.class, () ->
                calculator.calculatePriceScore(
                        30_000_000L, 20_000_000L,
                        15_000_000.0, 25_000_000.0
                )
        );
    }

    @Test
    void hallOutsideComparisonRangeShouldThrowException() {
        assertThrows(IllegalArgumentException.class, () ->
                calculator.calculatePriceScore(
                        30_000_000L, 30_000_000L,
                        15_000_000.0, 25_000_000.0
                )
        );
    }

    // ==================================================
    // 3. 규모 적합도 (최대 20점)
    // ==================================================

    @Test
    void suitableGuestSizeShouldReturn20() {
        double score = calculator.calculateSizeScore(
                100, 150, 100
        );

        assertEquals(20.0, score, 0.0001);
    }

    @Test
    void equalGuestMidAndGuaranteeShouldReturn20() {
        double score = calculator.calculateSizeScore(
                100, 150, 125
        );

        assertEquals(20.0, score, 0.0001);
    }

    @Test
    void higherGuaranteeShouldReturn12Point5() {
        double score = calculator.calculateSizeScore(
                100, 150, 200
        );

        assertEquals(12.5, score, 0.0001);
    }

    @Test
    void zeroGuaranteeShouldReturn20() {
        double score = calculator.calculateSizeScore(
                100, 150, 0
        );

        assertEquals(20.0, score, 0.0001);
    }

    @Test
    void unknownGuestRangeShouldUse175() {
        // 하객 수 미정 → 150~200명
        double score = calculator.calculateSizeScore(
                150, 200, 250
        );

        assertEquals(14.0, score, 0.0001);
    }

    @Test
    void over300GuestsShouldUse350() {
        // 300명 이상 → 300~400명
        double score = calculator.calculateSizeScore(
                300, 400, 400
        );

        assertEquals(17.5, score, 0.0001);
    }

    @Test
    void missingGuaranteeShouldThrowException() {
        assertThrows(IllegalArgumentException.class, () ->
                calculator.calculateSizeScore(
                        100, 150, null
                )
        );
    }

    @Test
    void invalidGuestRangeShouldThrowException() {
        assertThrows(IllegalArgumentException.class, () ->
                calculator.calculateSizeScore(
                        150, 100, 120
                )
        );
    }

    @Test
    void negativeGuaranteeShouldThrowException() {
        assertThrows(IllegalArgumentException.class, () ->
                calculator.calculateSizeScore(
                        100, 150, -1
                )
        );
    }

    // ==================================================
    // 4. 총점 계산 및 가중치 재분배
    // ==================================================

    @Test
    void allScoresShouldSumTo100() {
        double score = calculator.calculateTotalScore(
                50.0, 30.0, 20.0
        );

        assertEquals(100.0, score, 0.0001);
    }

    @Test
    void partialScoresShouldSumCorrectly() {
        double score = calculator.calculateTotalScore(
                37.5, 15.0, 12.5
        );

        assertEquals(65.0, score, 0.0001);
    }

    @Test
    void missingBudgetShouldRedistributeWeights() {
        double score = calculator.calculateTotalScore(
                null, 20.0, 20.0
        );

        assertEquals(80.0, score, 0.0001);
    }

    @Test
    void missingBudgetWithFullRemainingScoresShouldReturn100() {
        double score = calculator.calculateTotalScore(
                null, 30.0, 20.0
        );

        assertEquals(100.0, score, 0.0001);
    }

    @Test
    void singleCandidateShouldExcludePriceScore() {
        double score = calculator.calculateTotalScore(
                50.0, null, 20.0
        );

        assertEquals(100.0, score, 0.0001);
    }

    @Test
    void missingSizeShouldRedistributeWeights() {
        double score = calculator.calculateTotalScore(
                40.0, 20.0, null
        );

        assertEquals(75.0, score, 0.0001);
    }

    @Test
    void onlyBudgetScoreShouldBeNormalized() {
        double score = calculator.calculateTotalScore(
                25.0, null, null
        );

        assertEquals(50.0, score, 0.0001);
    }

    @Test
    void onlyPriceScoreShouldBeNormalized() {
        double score = calculator.calculateTotalScore(
                null, 15.0, null
        );

        assertEquals(50.0, score, 0.0001);
    }

    @Test
    void onlySizeScoreShouldBeNormalized() {
        double score = calculator.calculateTotalScore(
                null, null, 10.0
        );

        assertEquals(50.0, score, 0.0001);
    }

    @Test
    void zeroScoreShouldNotBeExcluded() {
        double score = calculator.calculateTotalScore(
                0.0, 30.0, 20.0
        );

        assertEquals(50.0, score, 0.0001);
    }

    @Test
    void allZeroScoresShouldReturn0() {
        double score = calculator.calculateTotalScore(
                0.0, 0.0, 0.0
        );

        assertEquals(0.0, score, 0.0001);
    }

    @Test
    void allScoresMissingShouldThrowException() {
        assertThrows(IllegalArgumentException.class, () ->
                calculator.calculateTotalScore(
                        null, null, null
                )
        );
    }

    // ==================================================
    // 5. 잘못된 점수 입력 검증
    // ==================================================

    @Test
    void invalidBudgetScoreShouldThrowException() {
        assertThrows(IllegalArgumentException.class, () ->
                calculator.calculateTotalScore(
                        55.0, 20.0, 10.0
                )
        );
    }

    @Test
    void invalidPriceScoreShouldThrowException() {
        assertThrows(IllegalArgumentException.class, () ->
                calculator.calculateTotalScore(
                        30.0, 35.0, 10.0
                )
        );
    }

    @Test
    void invalidSizeScoreShouldThrowException() {
        assertThrows(IllegalArgumentException.class, () ->
                calculator.calculateTotalScore(
                        30.0, 20.0, 25.0
                )
        );
    }

    @Test
    void negativeScoreShouldThrowException() {
        assertThrows(IllegalArgumentException.class, () ->
                calculator.calculateTotalScore(
                        -1.0, 20.0, 10.0
                )
        );
    }

    @Test
    void nanScoreShouldThrowException() {
        assertThrows(IllegalArgumentException.class, () ->
                calculator.calculateTotalScore(
                        Double.NaN, 20.0, 10.0
                )
        );
    }

    @Test
    void infiniteScoreShouldThrowException() {
        assertThrows(IllegalArgumentException.class, () ->
                calculator.calculateTotalScore(
                        30.0, Double.POSITIVE_INFINITY, 10.0
                )
        );
    }
}