package com.fuwuwaibao.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fuwuwaibao.entity.MovieContentInfo;
import com.fuwuwaibao.mapper.BuyTicketMapper;
import com.fuwuwaibao.webcontroller.MovieSearchController;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

class MovieSearchTest {
    final BuyTicketMapper mapper = mock(BuyTicketMapper.class);
    final RestClient.Builder builder = RestClient.builder().baseUrl("http://es:9200");
    final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    final MovieSearchService service = new MovieSearchService(mapper, new ObjectMapper(), builder.build());

    @Test
    void constructionDoesNotConnectToElasticsearchOrDatabase() {
        verifyNoInteractions(mapper);
        server.verify();
    }

    @Test
    void searchesChineseFieldsAndPreservesTheOriginalMovieIdAndPoster() {
        server.expect(requestTo("http://es:9200/cinema_movies/_search"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {"size":20,"query":{"multi_match":{"query":"孤注",
                        "fields":["movie_name^3","zhuyan","english_name"],"operator":"and"}}}
                        """))
                .andRespond(withSuccess("""
                        {"hits":{"hits":[{"_source":{"id":7,"movie_name":"孤注一掷","url":"/icon/7.jpg"}}]}}
                        """, MediaType.APPLICATION_JSON));
        assertThat(service.search(" 孤注 ", 20)).singleElement().satisfies(movie -> {
            assertThat(movie.getId()).isEqualTo(7);
            assertThat(movie.getUrl()).isEqualTo("/icon/7.jpg");
        });
        verifyNoInteractions(mapper);
        server.verify();
    }

    @Test
    void blankSearchUsesMatchAllAndCapsTheResultSize() {
        server.expect(requestTo("http://es:9200/cinema_movies/_search"))
                .andExpect(content().json("{\"size\":50,\"query\":{\"match_all\":{}}}"))
                .andRespond(withSuccess("{\"hits\":{\"hits\":[]}}", MediaType.APPLICATION_JSON));
        assertThat(service.search("  ", 1000)).isEmpty();
        server.verify();
    }

    @Test
    void syncBuildsNewIndexBeforeSwitchingTheAliasAndNeverDeletesOldData() {
        MovieContentInfo movie = new MovieContentInfo(); movie.setId(2); movie.setMovie_name("韩战");
        when(mapper.get_moviecontent3()).thenReturn(List.of(movie));
        server.expect(requestTo("http://es:9200/_alias/cinema_movies"))
                .andRespond(withSuccess("{\"cinema_movies_old\":{}}", MediaType.APPLICATION_JSON));
        AtomicReference<String> index = new AtomicReference<>();
        server.expect(request -> {
            assertThat(request.getMethod()).isEqualTo(HttpMethod.PUT);
            String path = request.getURI().getPath();
            assertThat(path).matches("/cinema_movies_[a-f0-9]{32}");
            index.set(path.substring(1));
        }).andExpect(content().string(org.hamcrest.Matchers.containsString("cjk")))
                .andRespond(withSuccess());
        server.expect(request -> assertThat(request.getURI().getPath()).isEqualTo("/" + index.get() + "/_doc/2"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("韩战")))
                .andRespond(withSuccess());
        server.expect(request -> assertThat(request.getURI().getPath()).isEqualTo("/" + index.get() + "/_refresh"))
                .andRespond(withSuccess());
        server.expect(requestTo("http://es:9200/_aliases"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("cinema_movies_old")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"add\"")))
                .andRespond(withSuccess());
        assertThat(service.sync()).isEqualTo(1);
        verify(mapper).get_moviecontent3(); verifyNoMoreInteractions(mapper);
        server.verify();
    }

    @Test
    void failedIndexWriteDoesNotSwitchOrDeleteTheWorkingAlias() {
        MovieContentInfo movie = new MovieContentInfo(); movie.setId(1);
        when(mapper.get_moviecontent3()).thenReturn(List.of(movie));
        server.expect(requestTo("http://es:9200/_alias/cinema_movies"))
                .andRespond(withSuccess("{\"cinema_movies_old\":{}}", MediaType.APPLICATION_JSON));
        server.expect(method(HttpMethod.PUT)).andRespond(withSuccess());
        server.expect(method(HttpMethod.PUT)).andRespond(withServerError());
        assertThatThrownBy(service::sync).isInstanceOf(RestClientException.class);
        server.verify();
    }

    @Test
    void databaseFailureLeavesElasticsearchUntouched() {
        when(mapper.get_moviecontent3()).thenThrow(new IllegalStateException("database unavailable"));
        assertThatThrownBy(service::sync).isInstanceOf(IllegalStateException.class);
        server.verify();
    }

    @Test
    void firstImportSupportsAnEmptyDatabaseWithoutAnExistingAlias() {
        when(mapper.get_moviecontent3()).thenReturn(List.of());
        server.expect(requestTo("http://es:9200/_alias/cinema_movies"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(method(HttpMethod.PUT)).andRespond(withSuccess());
        server.expect(method(HttpMethod.POST)).andRespond(withSuccess());
        server.expect(requestTo("http://es:9200/_aliases"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("\"remove\""))))
                .andRespond(withSuccess());
        assertThat(service.sync()).isZero(); server.verify();
    }

    @Test
    void unavailableSearchReturns503AndInvalidKeywordsReturn400() throws Exception {
        MovieSearchService unavailable = mock(MovieSearchService.class);
        when(unavailable.search("孤注", 20)).thenThrow(new RestClientException("offline"));
        var mvc = MockMvcBuilders.standaloneSetup(new MovieSearchController(unavailable)).build();
        mvc.perform(get("/api/search/movies").param("keyword", "孤注"))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.message").isString());
        mvc.perform(get("/api/search/movies").param("keyword", "a".repeat(101)))
                .andExpect(status().isBadRequest());
    }
}
