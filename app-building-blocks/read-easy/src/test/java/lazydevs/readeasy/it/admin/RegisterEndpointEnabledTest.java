package lazydevs.readeasy.it.admin;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.net.http.HttpResponse;

import static lazydevs.readeasy.it.admin.RegisterEndpointHelper.NEW_QUERY;
import static lazydevs.readeasy.it.admin.RegisterEndpointHelper.register;
import static lazydevs.readeasy.it.admin.RegisterEndpointHelper.runList;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/** With readeasy.admin.enabled=true the endpoint works: it registers a query that can then be run. */
@SpringBootTest(classes = RegisterEndpointEnabledTest.HostApp.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "readeasy.admin.enabled=true")
@ActiveProfiles("readeasy-it")
class RegisterEndpointEnabledTest {

    @SpringBootApplication
    static class HostApp {
    }

    @Value("${local.server.port}") int port;

    @Test
    void registerWorksWhenAdminEnabled() throws Exception {
        HttpResponse<String> response = register(port, "ok", NEW_QUERY);
        assertNotEquals(404, response.statusCode(), response.body());
        assertEquals(200, runList(port, "ok.injected").statusCode());
    }
}
