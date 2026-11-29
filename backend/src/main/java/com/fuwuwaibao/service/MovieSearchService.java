package com.fuwuwaibao.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fuwuwaibao.entity.MovieContentInfo;
import com.fuwuwaibao.mapper.BuyTicketMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.*;

/** Optional search index: no external calls during application startup. */
@Service
public class MovieSearchService {
    private static final String ALIAS = "cinema_movies";
    private final BuyTicketMapper movies;
    private final ObjectMapper json;
    private final RestClient es;

    @Autowired
    public MovieSearchService(BuyTicketMapper movies, ObjectMapper json,
                              @Value("${cinema.elasticsearch.url:http://localhost:9200}") String url) {
        this(movies, json, client(url));
    }

    MovieSearchService(BuyTicketMapper movies, ObjectMapper json, RestClient es) {
        this.movies = movies;
        this.json = json;
        this.es = es;
    }

    private static RestClient client(String url) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(10000);
        return RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    /** Build a complete new index, then atomically switch the read alias. Never changes MySQL. */
    public synchronized int sync() {
        List<MovieContentInfo> documents = movies.get_moviecontent3();
        List<Map<String, Object>> actions = new ArrayList<>();
        try {
            JsonNode current = es.get().uri("/_alias/" + ALIAS).retrieve().body(JsonNode.class);
            if (current == null || !current.isObject()) throw new IllegalStateException("无效的索引响应");
            current.fieldNames().forEachRemaining(index -> actions.add(Map.of("remove",
                    Map.of("index", index, "alias", ALIAS))));
        } catch (HttpClientErrorException.NotFound ignored) {
            // First import: there is no search alias yet.
        }
        String index = ALIAS + "_" + UUID.randomUUID().toString().replace("-", "");
        Map<String, Object> chinese = Map.of("type", "text", "analyzer", "cjk");
        es.put().uri("/" + index).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("settings", Map.of("number_of_shards", 1, "number_of_replicas", 0),
                        "mappings", Map.of("dynamic", false, "properties", Map.of(
                                "id", Map.of("type", "integer"), "movie_name", chinese,
                                "zhuyan", chinese, "english_name", Map.of("type", "text")))))
                .retrieve().toBodilessEntity();
        for (MovieContentInfo movie : documents) {
            es.put().uri("/" + index + "/_doc/{id}", movie.getId())
                    .contentType(MediaType.APPLICATION_JSON).body(movie).retrieve().toBodilessEntity();
        }
        es.post().uri("/" + index + "/_refresh").retrieve().toBodilessEntity();
        actions.add(Map.of("add", Map.of("index", index, "alias", ALIAS)));
        es.post().uri("/_aliases").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("actions", actions)).retrieve().toBodilessEntity();
        // Retain old generations, including uncertain outcomes after network timeouts.
        // Deleting them automatically could destroy the active alias's data.
        return documents.size();
    }

    public List<MovieContentInfo> search(String keyword, int size) {
        String text = keyword == null ? "" : keyword.trim();
        Map<String, Object> query = text.isEmpty() ? Map.of("match_all", Map.of()) : Map.of(
                "multi_match", Map.of("query", text,
                        "fields", List.of("movie_name^3", "zhuyan", "english_name"), "operator", "and"));
        JsonNode response = es.post().uri("/" + ALIAS + "/_search")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("size", Math.max(1, Math.min(size, 50)), "query", query))
                .retrieve().body(JsonNode.class);
        if (response == null || !response.path("hits").path("hits").isArray()) {
            throw new IllegalStateException("搜索服务返回无效响应");
        }
        List<MovieContentInfo> result = new ArrayList<>();
        response.path("hits").path("hits").forEach(hit ->
                result.add(json.convertValue(hit.path("_source"), MovieContentInfo.class)));
        return result;
    }
}
