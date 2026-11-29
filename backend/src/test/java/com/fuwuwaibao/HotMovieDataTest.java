package com.fuwuwaibao;

import com.fuwuwaibao.entity.MovieContentInfo;
import com.fuwuwaibao.mapper.BuyTicketMapper;
import com.fuwuwaibao.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** All writes and bookings run against an isolated embedded H2 database, never real MySQL. */
@MybatisTest(properties = {"spring.sql.init.mode=never", "spring.datasource.generate-unique-name=true"})
@Import({BuyTicketService.class, TicketOrderService.class, SeatLockService.class})
class HotMovieDataTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired BuyTicketMapper mapper;
    @Autowired BuyTicketService catalog;
    @Autowired TicketOrderService tickets;
    @MockBean CacheService cache;

    @BeforeEach
    void setup() {
        jdbc.execute("SET MODE MySQL");
        // H2 only: reset this class's embedded database so DDL commits cannot leak fixtures between tests.
        jdbc.execute("DROP ALL OBJECTS");
        jdbc.execute("CREATE TABLE IF NOT EXISTS movie_content (id INT AUTO_INCREMENT PRIMARY KEY," +
                "movie_name VARCHAR(100),english_name VARCHAR(100),style VARCHAR(100),huang VARCHAR(200)," +
                "start VARCHAR(200),duration VARCHAR(50),score_name VARCHAR(100),score VARCHAR(20)," +
                "score_number VARCHAR(50),number VARCHAR(100),content TEXT,zhuyan VARCHAR(200)," +
                "address VARCHAR(100),url VARCHAR(255),choice INT)");
        jdbc.execute("CREATE TABLE IF NOT EXISTS buyTicket (buy_id INT AUTO_INCREMENT PRIMARY KEY,id INT," +
                "movie_name VARCHAR(100),time VARCHAR(20),time_start VARCHAR(20),time_end VARCHAR(20)," +
                "type VARCHAR(30),seat VARCHAR(100),price VARCHAR(30),vip_price VARCHAR(30))");
        jdbc.execute("CREATE TABLE IF NOT EXISTS seatings(id INT PRIMARY KEY,state INT)");
        jdbc.execute("INSERT INTO seatings VALUES(1,1),(2,1),(3,3)");
        for (String table : List.of("user", "member", "admin")) {
            jdbc.execute("CREATE TABLE IF NOT EXISTS `" + table + "`(id INT PRIMARY KEY)");
            jdbc.execute("INSERT INTO `" + table + "` VALUES(2)");
        }
        executeSql("db/middleware.sql");
        seed();
    }

    private void seed() {
        executeSql("db/demo-hot-movies.sql");
    }

    private void executeSql(String resource) {
        ResourceDatabasePopulator populator = new ResourceDatabasePopulator(new ClassPathResource(resource));
        populator.setSqlScriptEncoding("UTF-8");
        populator.execute(jdbc.getDataSource());
    }

    @Test
    void addsThreeShowingMoviesWithCompleteFieldsAndTwoShowsEach() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM movie_content WHERE choice=2", Integer.class)).isEqualTo(3);
        assertThat(mapper.get_moviecontent3()).hasSize(3).allSatisfy(movie -> {
            assertThat(movie.getId()).isPositive();
            assertThat(movie.getMovie_name()).contains("演示");
            assertThat(movie.getZhuyan()).isNotBlank();
            assertThat(movie.getUrl()).startsWith("/icon/");
            assertThat(mapper.get_buyticket(String.valueOf(movie.getId()))).hasSize(2);
        });
    }

    @Test
    void repeatImportDoesNotDuplicateMoviesOrShows() {
        seed(); seed();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM movie_content", Integer.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM buyTicket", Integer.class)).isEqualTo(6);
    }

    @Test
    void importPreservesExistingFilmsAndShows() {
        jdbc.update("INSERT INTO movie_content(movie_name,english_name,choice) VALUES('原有电影','Existing',1)");
        int existingId = jdbc.queryForObject("SELECT id FROM movie_content WHERE english_name='Existing'", Integer.class);
        jdbc.update("INSERT INTO buyTicket(id,movie_name,price) VALUES(?, '原有电影','88.0起')", existingId);
        seed();
        assertThat(jdbc.queryForObject("SELECT choice FROM movie_content WHERE id=?", Integer.class, existingId)).isEqualTo(1);
        assertThat(mapper.get_buyticket(String.valueOf(existingId))).singleElement()
                .satisfies(show -> assertThat(show.getPrice()).isEqualTo("88.0起"));
    }

    @Test
    void originalMovieListAndDetailsCanReadNewFilms() {
        List<MovieContentInfo> movies = catalog.get_moviecontent3();
        assertThat(movies).hasSize(3);
        for (MovieContentInfo movie : movies) {
            assertThat(catalog.get_moviecontent(movie.getId())).singleElement()
                    .satisfies(detail -> assertThat(detail.getMovie_name()).isEqualTo(movie.getMovie_name()));
        }
        verify(cache).set(eq("cinema:movie:list"), eq(movies), any());
    }

    @Test
    void newShowSupportsBookingMemberPriceAndRequestRetries() {
        int showId = jdbc.queryForObject("SELECT b.buy_id FROM buyTicket b JOIN movie_content m ON b.id=m.id " +
                "WHERE m.english_name='Star Voyage Demo' AND b.time_start='14:00'", Integer.class);
        var order = tickets.book(2, 2, showId, List.of(1, 2), "demo-film-member-001");
        assertThat((BigDecimal)order.get("price")).isEqualByComparingTo("57.60");
        assertThat(order.get("name")).isEqualTo("星海远航（演示）");
        assertThat(tickets.book(2, 2, showId, List.of(1, 2), "demo-film-member-001").get("id")).isEqualTo(order.get("id"));
        assertThat(tickets.orders(2, 2)).hasSize(1);
        assertThat(tickets.orders(2, 1)).isEmpty();
    }

    @Test
    void soldSeatInNewShowRejectsAnotherBuyer() {
        int showId = jdbc.queryForObject("SELECT MIN(buy_id) FROM buyTicket", Integer.class);
        tickets.book(2, 1, showId, List.of(1), "demo-film-first-001");
        assertThatThrownBy(() -> tickets.book(2, 2, showId, List.of(1), "demo-film-second-001"))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ticket_order", Integer.class)).isEqualTo(1);
    }
}
