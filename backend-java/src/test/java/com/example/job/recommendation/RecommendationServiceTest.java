package com.example.job.recommendation;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * 验证 Java 是否按约定调用 Python /api/py/recommend（无需真实启动 Python）。
 */
@SpringBootTest
@ActiveProfiles("test")
class RecommendationServiceTest {

    @Autowired
    private RestTemplate restTemplate;

    @Autowired
    private RecommendationService recommendationService;

    private MockRestServiceServer mockServer;

    @BeforeEach
    void setUp() {
        mockServer = MockRestServiceServer.bindTo(restTemplate).build();
    }

    @AfterEach
    void tearDown() {
        mockServer.reset();
    }

    @Test
    void recommendPostsJobsAndResumeToPython() {
        String pyResponse = """
                {"jobs":[{"job_id":1,"title":"高级 Java 后端工程师","score":0.95}],"resume_length":12}
                """;

        mockServer.expect(ExpectedCount.once(), requestTo("http://127.0.0.1:5000/api/py/recommend"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(pyResponse, MediaType.APPLICATION_JSON));

        Map<String, Object> result = recommendationService.recommend("test resume", 3, 500);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> jobs = (List<Map<String, Object>>) result.get("jobs");
        assertThat(jobs).hasSize(1);
        assertThat(jobs.get(0).get("score")).isEqualTo(0.95);

        mockServer.verify();
    }
}
