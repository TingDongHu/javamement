package com.example.job.job;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class JobSimilarJobKey implements Serializable {
    private Long sourceJobId;
    private Long targetJobId;
}
