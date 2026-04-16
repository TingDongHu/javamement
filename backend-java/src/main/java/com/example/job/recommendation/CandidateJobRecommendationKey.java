package com.example.job.recommendation;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class CandidateJobRecommendationKey implements Serializable {
    private Long userId;
    private Long jobId;
}
