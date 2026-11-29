package com.fuwuwaibao;

import com.fuwuwaibao.entity.MovieContentInfo;
import com.fuwuwaibao.service.MovieSearchService;
import com.fuwuwaibao.webcontroller.MovieSearchController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class MovieSearchControllerTest {
    private MovieSearchService service;
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        service = mock(MovieSearchService.class);
        mvc = MockMvcBuilders.standaloneSetup(new MovieSearchController(service)).build();
    }

    @Test
    void chineseSearchReturnsMovieIdNameAndPoster() throws Exception {
        MovieContentInfo movie = new MovieContentInfo();
        movie.setId(3); movie.setMovie_name("星海远航（演示）"); movie.setUrl("/icon/12 (2).jpg");
        when(service.search("星海远航",20)).thenReturn(List.of(movie));
        mvc.perform(get("/api/search/movies").param("keyword","星海远航"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(3))
                .andExpect(jsonPath("$[0].movie_name").value("星海远航（演示）"))
                .andExpect(jsonPath("$[0].url").value("/icon/12 (2).jpg"));
    }

    @Test
    void unmatchedSearchReturnsAnEmptyArray() throws Exception {
        when(service.search("不存在的电影",20)).thenReturn(List.of());
        mvc.perform(get("/api/search/movies").param("keyword","不存在的电影"))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
    }

    @Test
    void omittedKeywordUsesEmptyQueryAndDefaultSize() throws Exception {
        when(service.search("",20)).thenReturn(List.of());
        mvc.perform(get("/api/search/movies")).andExpect(status().isOk());
        verify(service).search("",20);
    }

    @Test
    void synchronizationIsPostOnlyAndReportsImportedCount() throws Exception {
        when(service.sync()).thenReturn(5);
        mvc.perform(post("/api/search/movies/sync")).andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(5));
        mvc.perform(get("/api/search/movies/sync")).andExpect(status().isMethodNotAllowed());
        verify(service,times(1)).sync();
    }
}
