package org.esup_portail.esup_stage.controller;

import org.esup_portail.esup_stage.service.AppConfigService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ThemeCSSControllerTest {

    private ThemeCSSController controller;
    private AppConfigService appConfigService;

    @BeforeEach
    void setUp() {
        controller = new ThemeCSSController();
        appConfigService = mock(AppConfigService.class);
        ReflectionTestUtils.setField(controller, "appConfigService", appConfigService);
    }

    @Test
    void themeCssDelegueAuServiceDynamique() throws Exception {
        when(appConfigService.getThemeCss()).thenReturn(":root { --primaryColor: #2e4588; }");

        String css = controller.themeCSS();

        assertThat(css).contains("--primaryColor: #2e4588;");
        verify(appConfigService).getThemeCss();
    }
}
