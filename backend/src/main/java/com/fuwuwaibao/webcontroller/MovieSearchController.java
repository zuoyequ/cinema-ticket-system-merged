package com.fuwuwaibao.webcontroller;

import com.fuwuwaibao.entity.MovieContentInfo;
import com.fuwuwaibao.service.MovieSearchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClientException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/search/movies")
public class MovieSearchController {
    private static final Logger log = LoggerFactory.getLogger(MovieSearchController.class);
    private final MovieSearchService search;
    public MovieSearchController(MovieSearchService search) { this.search = search; }

    @GetMapping
    public List<MovieContentInfo> search(@RequestParam(defaultValue = "") String keyword,
                                         @RequestParam(defaultValue = "20") int size) {
        if (keyword.length() > 100) throw new org.springframework.web.server.ResponseStatusException(
                HttpStatus.BAD_REQUEST, "搜索关键词不能超过100个字符");
        return search.search(keyword, size);
    }

    /** Local demonstration maintenance endpoint; protect it before public deployment. */
    @PostMapping("/sync")
    public Map<String, Object> sync() {
        return Map.of("message", "电影索引同步完成", "count", search.sync());
    }

    @ExceptionHandler({RestClientException.class, IllegalStateException.class})
    public ResponseEntity<Map<String, String>> unavailable(RuntimeException error) {
        log.warn("电影搜索请求失败", error);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
                "message", "搜索暂不可用，请启动 Elasticsearch 并同步电影数据；原有浏览和购票可继续使用"));
    }
}
