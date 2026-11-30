package com.fuwuwaibao;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
		"spring.datasource.url=jdbc:h2:mem:cinema-smoke;MODE=MySQL;DB_CLOSE_DELAY=-1",
		"spring.datasource.driver-class-name=org.h2.Driver",
		"spring.datasource.username=sa",
		"spring.datasource.password=",
		"zookeeper.enabled=false"
})
class FuwuwaibaoApplicationTests {

	@Test
	void contextLoads() {
	}

}
