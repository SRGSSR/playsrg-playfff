package ch.srgssr.playfff.controller;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jayway.jsonpath.JsonPath;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.junit4.SpringRunner;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Recommendation API contract, with the real Integration Layer.
 * Recommended content depends on live IL data: only check what holds whatever the content is.
 * The recommendation logic is covered by the mocked `RecommendationService*Tests` classes.
 */
@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class RecommendationIntegrationTest {
    private static final String IL_MEDIA_LIST_BY_URNS_URL = "https://il.srgssr.ch/integrationlayer/2.0/mediaList/byUrns.json?urns=";

    private MockMvc mvc;

    @Autowired
    private WebApplicationContext context;

    @Before
    public void setup() {
        mvc = MockMvcBuilders
                .webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    @Test
    public void getRecommendationRTSVideo() throws Exception {
        checkRecommendation("urn:rts:video:9691670");
    }

    @Test
    public void getRecommendationRTSAudioFull() throws Exception {
        checkRecommendation("urn:rts:audio:9866170");
    }

    @Test
    public void getRecommendationRTSAudioClip() throws Exception {
        checkRecommendation("urn:rts:audio:10163388");
    }

    @Test
    public void getRecommendationSRFVideo() throws Exception {
        checkRecommendation("urn:srf:video:859dc7e6-a155-41da-9d34-8f4eb800f73c");
    }

    @Test
    public void getRecommendationSRFAudio() throws Exception {
        checkRecommendation("urn:srf:audio:e4a1378c-db5f-4f96-a15b-ac32043c4440");
    }

    @Test
    public void getRecommendationSwisstxtSRF() throws Exception {
        checkRecommendation("urn:swisstxt:video:srf:794403");
    }

    @Test
    public void getRecommendationSwisstxtRTS() throws Exception {
        checkRecommendation("urn:swisstxt:video:rts:794404");
    }

    @Test
    public void getRecommendationSwisstxtRSI() throws Exception {
        checkRecommendation("urn:swisstxt:video:rsi:794405");
    }

    // The `.json` extension and `standalone` variants are the same for all URNs: check them once, to limit live IL requests.
    @Test
    public void getRecommendationExtensionAndStandaloneVariants() throws Exception {
        String mediaURN = "urn:srf:video:859dc7e6-a155-41da-9d34-8f4eb800f73c";
        for (String extension : new String[]{"", ".json"}) {
            for (String standalone : new String[]{"false", "true"}) {
                checkRecommendation("continuousPlayback", mediaURN + extension, mediaURN, standalone);
            }
        }
    }

    private void checkRecommendation(String mediaURN) throws Exception {
        for (String purpose : new String[]{"continuousPlayback", "relatedContent"}) {
            checkRecommendation(purpose, mediaURN, mediaURN, "false");
        }
    }

    private void checkRecommendation(String purpose, String path, String mediaURN, String standalone) throws Exception {
        checkRecommendationV1URNFormat(purpose, path, mediaURN, standalone);
        checkRecommendationV1MediaFormat(purpose, path, standalone);
        checkRecommendationV2(purpose, path, mediaURN, standalone);
    }

    // Returns an URN list, with the requested URN first if not empty.
    private void checkRecommendationV1URNFormat(String purpose, String path, String mediaURN, String standalone) throws Exception {
        String json = mvc.perform(get("/api/v1/playlist/recommendation/" + purpose + "/" + path).param("standalone", standalone).param("format", "urn"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andReturn().getResponse().getContentAsString();

        List<String> urns = JsonPath.read(json, "$");
        if (!urns.isEmpty()) {
            Assert.assertEquals(mediaURN, urns.get(0));
        }
    }

    // Redirects to an IL media list, which exists even for an empty URN list.
    private void checkRecommendationV1MediaFormat(String purpose, String path, String standalone) throws Exception {
        String location = mvc.perform(get("/api/v1/playlist/recommendation/" + purpose + "/" + path).param("standalone", standalone))
                .andExpect(status().isFound())
                .andExpect(content().string(""))
                .andReturn().getResponse().getHeader("Location");

        Assert.assertNotNull(location);
        Assert.assertTrue(location, location.startsWith(IL_MEDIA_LIST_BY_URNS_URL));

        ResponseEntity<MediaListResult> response = new RestTemplate().exchange(location, HttpMethod.GET, null, MediaListResult.class);
        Assert.assertEquals(HttpStatus.OK, response.getStatusCode());
        Assert.assertNotNull(response.getBody());
        Assert.assertNotNull(response.getBody().mediaList);
    }

    // Returns a recommended list object, with the requested URN first and a recommendation id if not empty.
    private void checkRecommendationV2(String purpose, String path, String mediaURN, String standalone) throws Exception {
        String json = mvc.perform(get("/api/v2/playlist/recommendation/" + purpose + "/" + path).param("standalone", standalone))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isMap())
                .andExpect(jsonPath("$.urns").isArray())
                .andReturn().getResponse().getContentAsString();

        List<String> urns = JsonPath.read(json, "$.urns");
        if (!urns.isEmpty()) {
            Assert.assertEquals(mediaURN, urns.get(0));
            Assert.assertNotNull(JsonPath.read(json, "$.recommendationId"));
        }
    }

    static class MediaListResult {
        @JsonProperty("mediaList")
        List<Object> mediaList;
    }
}
