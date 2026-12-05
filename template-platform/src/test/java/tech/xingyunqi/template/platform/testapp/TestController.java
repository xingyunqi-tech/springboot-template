package tech.xingyunqi.template.platform.testapp;

import jakarta.annotation.security.PermitAll;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tech.xingyunqi.template.platform.security.CurrentUser;

@RestController
@RequestMapping("/test")
public class TestController {

    @PermitAll
    @GetMapping("/ping")
    public String ping() {
        return "pong";
    }

    @PermitAll
    @PostMapping("/echo")
    public Map<String, Object> echo(@RequestBody Map<String, Object> body) {
        return body;
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/me")
    public String me() {
        return CurrentUser.require().id().toString();
    }

    @PreAuthorize("hasAuthority('user:write')")
    @PostMapping("/admin")
    public void admin() {}
}
