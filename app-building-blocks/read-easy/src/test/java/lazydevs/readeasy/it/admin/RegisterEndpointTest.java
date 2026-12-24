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

/**
 * POST /read/register must be gated by readeasy.admin.enabled. It can define or overwrite queries, so with the flag
 * off (the default) it must not act: it returns 404, not 200, and defines nothing. A @ConditionalOnProperty on the
 * handler method does not achieve this, which is the regression this guards against.
 */
@SpringBootTest(classes = RegisterEndpointTest.HostApp.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("readeasy-it")
class RegisterEndpointTest {

    @SpringBootApplication
    static class HostApp {
    }

    @Value("${local.server.port}") int port;

    @Test
    void registerReturns404WhenAdminDisabled() throws Exception {
        java.net.http.HttpResponse<String> response = register(port, "new", NEW_QUERY);
        assertEquals(404, response.statusCode(), response.body());
        // The query was not defined: running it does not succeed (the exact error status depends on the
        // host app's exception handling, so assert only that it is not a successful 200).
        assertNotEquals(200, runList(port, "new.injected").statusCode());
    }
}
