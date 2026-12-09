package com.ratchetrelay.ui.config;

import java.time.Duration;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * The app's built code files under {@code /assets/}: kept by browsers for a year and never asked
 * for again ({@code Cache-Control: public, max-age=31536000, immutable}). Each file's name carries
 * its content's hash, so a new build is new names. Everything else, the app's page included, keeps
 * Spring Security's {@code no-store}, so a reload always gets the page that names the current
 * files.
 */
@Configuration(proxyBeanMethods = false)
public class AssetsConfiguration implements WebMvcConfigurer {

  /** Where the frontend's jar puts the built files. */
  static final String LOCATION = "classpath:/META-INF/resources/assets/";

  /** How browsers may keep a built file. */
  static final CacheControl CACHE =
      CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable();

  @Override
  public void addResourceHandlers(ResourceHandlerRegistry registry) {
    registry.addResourceHandler("/assets/**").addResourceLocations(LOCATION).setCacheControl(CACHE);
  }
}
