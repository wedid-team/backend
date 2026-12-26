
package com.wedid.backend.recommendation.service;

import org.springframework.stereotype.Component;

@Component
public class RecommendationScoreCalculator {

    // 추천 항목별 최대 배점
    private static final double BUDGET_MAX_SCORE = 50.0;
    private static final double PRICE_MAX_SCORE = 30.0;
    private static final double SIZE_MAX_SCORE = 20.0;

    // 예산 초과 허용 비율
    private static final double BUDGET_ALPHA = 0.25;

    // 가격 경쟁력 평가 시 동일 가격으로 판단하는 기준
    private static final double PRICE_SIMILARITY_THRESHOLD = 0.01;

    public double calculateBudgetScore(
            long totalMin,
            long totalMax,
            Long budget
    ) {
        if (budget == null) {
            throw new IllegalArgumentException(
                    "Budget scoring is excluded when no budget is provided"
            );
        }

        if (budget <= 0) {
            throw new IllegalArgumentException("Budget must be positive");
        }

        if (totalMin < 0 || totalMax < totalMin) {
            throw new IllegalArgumentException("Invalid total cost range");
        }

        double halfScore = BUDGET_MAX_SCORE / 2.0;

        // 완전 적합: 최대 예상 비용까지 예산 이내
        if (totalMax <= budget) {
            return BUDGET_MAX_SCORE;
        }

        // 부분 적합: 최소 비용은 예산 이내, 최대 비용은 초과
        if (totalMin <= budget) {
            return halfScore + halfScore
                    * (budget - totalMin)
                    / (double) (totalMax - totalMin);
        }

        // 예산 초과: 초과율에 따라 0~25점
        return halfScore * Math.max(
                0.0,
                1.0 - (totalMin - (double) budget)
                        / (BUDGET_ALPHA * budget)
        );
    }

    public double calculatePriceScore(
            long hallMin,
            long hallMax,
            double lowestPrice,
            double highestPrice
    ) {
        if (hallMin < 0 || hallMax < hallMin) {
            throw new IllegalArgumentException("Invalid hall price range");
        }

        if (lowestPrice < 0 || highestPrice < lowestPrice) {
            throw new IllegalArgumentException(
                    "Invalid comparison price range"
            );
        }

        double hallMid = hallMin / 2.0 + hallMax / 2.0;

        if (hallMid < lowestPrice || hallMid > highestPrice) {
            throw new IllegalArgumentException(
                    "Hall midpoint is outside comparison price range"
            );
        }

        // 후보 가격이 동일하거나 가격 차이가 1% 이하인 경우
        if (lowestPrice == highestPrice ||
                (lowestPrice > 0 &&
                        (highestPrice - lowestPrice) / lowestPrice
                                <= PRICE_SIMILARITY_THRESHOLD)) {
            return PRICE_MAX_SCORE;
        }

        // 가격이 저렴할수록 높은 점수 부여
        return PRICE_MAX_SCORE * (highestPrice - hallMid)
                / (highestPrice - lowestPrice);
    }

    public double calculateSizeScore(
            int minGuests,
            int maxGuests,
            Integer guaranteedGuests
    ) {
        if (minGuests <= 0 || maxGuests < minGuests) {
            throw new IllegalArgumentException("Invalid guest range");
        }

        if (guaranteedGuests == null) {
            throw new IllegalArgumentException(
                    "Missing guaranteed guests: insufficient hall information"
            );
        }

        if (guaranteedGuests < 0) {
            throw new IllegalArgumentException("Invalid guaranteed guests");
        }

        // 최소 보증 인원이 0이면 제한 없음
        if (guaranteedGuests == 0) {
            return SIZE_MAX_SCORE;
        }

        // 하객 구간 중앙값
        double guestMid = minGuests / 2.0 + maxGuests / 2.0;

        // 하객 중앙값이 최소 보증 인원 이상
        if (guestMid >= guaranteedGuests) {
            return SIZE_MAX_SCORE;
        }

        // 최소 보증 인원이 더 많은 경우
        return SIZE_MAX_SCORE * guestMid / guaranteedGuests;
    }

    public double calculateTotalScore(
            Double budgetScore,
            Double priceScore,
            Double sizeScore
    ) {
        double earned = 0.0;
        double maximum = 0.0;

        if (budgetScore != null) {
            if (!Double.isFinite(budgetScore)
                    || budgetScore < 0
                    || budgetScore > BUDGET_MAX_SCORE) {
                throw new IllegalArgumentException("Invalid budget score");
            }

            earned += budgetScore;
            maximum += BUDGET_MAX_SCORE;
        }

        if (priceScore != null) {
            if (!Double.isFinite(priceScore)
                    || priceScore < 0
                    || priceScore > PRICE_MAX_SCORE) {
                throw new IllegalArgumentException("Invalid price score");
            }

            earned += priceScore;
            maximum += PRICE_MAX_SCORE;
        }

        if (sizeScore != null) {
            if (!Double.isFinite(sizeScore)
                    || sizeScore < 0
                    || sizeScore > SIZE_MAX_SCORE) {
                throw new IllegalArgumentException("Invalid size score");
            }

            earned += sizeScore;
            maximum += SIZE_MAX_SCORE;
        }

        if (maximum == 0) {
            throw new IllegalArgumentException("No applicable scores");
        }

        // 적용 가능한 평가 항목을 기준으로 100점 만점 환산
        return earned / maximum * 100.0;
    }
}
