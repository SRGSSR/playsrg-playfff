package ch.srgssr.playfff.controller;

import ch.srgssr.playfff.model.RecommendedList;
import ch.srgssr.playfff.service.IntegrationLayerRequest;
import ch.srgssr.playfff.service.RecommendationService;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit4.SpringRunner;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Arrays;

import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

/**
 * With `SRF_RECOMMENDATION_USED=false` (prod configuration), SRF related content uses the Pfff RE, with a mocked Integration Layer.
 */
@RunWith(SpringRunner.class)
@SpringBootTest
@TestPropertySource(locations = "classpath:application-test.properties", properties = "SRF_RECOMMENDATION_USED=false")
public class RecommendationServiceSrfFallbackTests {

    @Autowired
    private RecommendationService recommendationService;

    @Autowired
    private IntegrationLayerRequest integrationLayerRequest;

    private final RestTemplate mockRestTemplate = new RestTemplate();
    private RestTemplate savedRestTemplate;

    @Before
    public void init() {
        savedRestTemplate = integrationLayerRequest.getRestTemplate();
        integrationLayerRequest.setRestTemplate(mockRestTemplate);
    }

    @After
    public void finish() {
        integrationLayerRequest.setRestTemplate(savedRestTemplate);
    }

    @Test
    public void relatedContentUsesPfffRecommendation() throws URISyntaxException {
        for (String urn : Arrays.asList("urn:srf:video:1", "urn:srf:audio:1")) {
            // The Pfff RE starts by getting the media. An unknown media returns an empty list, without other IL requests.
            MockRestServiceServer mockServer = MockRestServiceServer.createServer(mockRestTemplate);
            mockServer.expect(requestTo(new URI(RecommendationServiceTests.IL_BASE_URL + "/media/byUrn/" + urn)))
                    .andExpect(method(HttpMethod.GET))
                    .andRespond(withStatus(HttpStatus.NOT_FOUND)
                            .contentType(MediaType.APPLICATION_JSON)
                            .body("{}"));

            RecommendedList recommendedList = recommendationService.getRecommendedUrns("relatedContent", urn, false);

            mockServer.verify();
            RecommendationServiceTests.assertEmptyList(recommendedList);
        }
    }
}
