package ch.srgssr.playfff.controller;

import ch.srgssr.playfff.helper.BaseResourceString;
import ch.srgssr.playfff.model.RecommendedList;
import ch.srgssr.playfff.service.IntegrationLayerRequest;
import ch.srgssr.playfff.service.RecommendationService;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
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
 * Recommendation engine routing, with a mocked Integration Layer.
 * The Pfff RE and Swisstxt algorithms are covered by the `RecommendationService*ResultTests` classes.
 */
@RunWith(SpringRunner.class)
@SpringBootTest
@TestPropertySource(locations = "classpath:application-test.properties")
public class RecommendationServiceTests {

    static final String IL_BASE_URL = "https://il.srgssr.ch:443/integrationlayer/2.0";

    @Autowired
    private RecommendationService recommendationService;

    @Autowired
    private IntegrationLayerRequest integrationLayerRequest;

    @Autowired
    private ApplicationContext applicationContext;

    private final RestTemplate mockRestTemplate = new RestTemplate();
    private RestTemplate savedRestTemplate;
    private MockRestServiceServer mockServer;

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
    public void continuousPlaybackUsesPfffRecommendation() throws URISyntaxException {
        for (String urn : Arrays.asList("urn:rts:video:1", "urn:rts:audio:1", "urn:srf:video:1", "urn:srf:audio:1", "urn:rsi:video:1", "urn:rsi:audio:1", "urn:rtr:video:1", "urn:rtr:audio:1", "urn:swi:video:1")) {
            assertPfffRecommendation("continuousplayback", urn);
        }
    }

    @Test
    public void relatedContentUsesPfffRecommendation() throws URISyntaxException {
        for (String urn : Arrays.asList("urn:rts:video:1", "urn:rts:audio:1", "urn:rsi:video:1", "urn:rsi:audio:1", "urn:rtr:video:1", "urn:rtr:audio:1", "urn:swi:video:1")) {
            assertPfffRecommendation("relatedContent", urn);
        }
    }

    @Test
    public void relatedContentUsesSrfRecommendation() throws URISyntaxException {
        for (String urn : Arrays.asList("urn:srf:video:1", "urn:srf:audio:1")) {
            mockServer = MockRestServiceServer.createServer(mockRestTemplate);
            expectGet("/mediaList/recommended/byUrn/" + urn, HttpStatus.OK, BaseResourceString.getString(applicationContext, "medialist-srf-recommended.json"));

            RecommendedList recommendedList = recommendationService.getRecommendedUrns("relatedContent", urn, false);

            mockServer.verify();
            Assert.assertTrue(recommendedList.getRecommendationId().startsWith("ch.srgssr.il:mediaList/recommended/byUrn/" + urn + "/"));
            Assert.assertEquals(Arrays.asList("urn:srf:video:r1", "urn:srf:video:r2"), recommendedList.getUrns());
        }
    }

    @Test
    public void relatedContentWithoutSrfRecommendationReturnsEmptyList() throws URISyntaxException {
        String urn = "urn:srf:video:1";
        mockServer = MockRestServiceServer.createServer(mockRestTemplate);
        expectGet("/mediaList/recommended/byUrn/" + urn, HttpStatus.OK, "{\"mediaList\":[]}");

        RecommendedList recommendedList = recommendationService.getRecommendedUrns("relatedContent", urn, false);

        mockServer.verify();
        assertEmptyList(recommendedList);
    }

    @Test
    public void pfffRecommendationForLivestreamReturnsEmptyList() throws URISyntaxException {
        String urn = "urn:srf:video:livestream";
        mockServer = MockRestServiceServer.createServer(mockRestTemplate);
        expectGet("/media/byUrn/" + urn, HttpStatus.OK, BaseResourceString.getString(applicationContext, "urn-srf-video-livestream.json"));

        RecommendedList recommendedList = recommendationService.getRecommendedUrns("continuousplayback", urn, false);

        mockServer.verify();
        assertEmptyList(recommendedList);
    }

    // The Pfff RE starts by getting the media. An unknown media returns an empty list, without other IL requests.
    private void assertPfffRecommendation(String purpose, String urn) throws URISyntaxException {
        mockServer = MockRestServiceServer.createServer(mockRestTemplate);
        expectGet("/media/byUrn/" + urn, HttpStatus.NOT_FOUND, "{}");

        RecommendedList recommendedList = recommendationService.getRecommendedUrns(purpose, urn, false);

        mockServer.verify();
        assertEmptyList(recommendedList);
    }

    private void expectGet(String path, HttpStatus status, String body) throws URISyntaxException {
        mockServer.expect(requestTo(new URI(IL_BASE_URL + path)))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(status)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body));
    }

    static void assertEmptyList(RecommendedList recommendedList) {
        Assert.assertNull(recommendedList.getRecommendationId());
        Assert.assertNotNull(recommendedList.getUrns());
        Assert.assertTrue(recommendedList.getUrns().isEmpty());
    }
}
