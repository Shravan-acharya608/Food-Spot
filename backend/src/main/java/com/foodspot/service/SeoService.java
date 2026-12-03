package com.foodspot.service;

import com.foodspot.config.AppProperties;
import com.foodspot.model.MenuItem;
import com.foodspot.model.MenuItemAvailability;
import com.foodspot.model.Restaurant;
import com.foodspot.model.RestaurantApprovalStatus;
import com.foodspot.repository.MenuRepository;
import com.foodspot.repository.RestaurantRepository;
import com.foodspot.utility.SlugUtils;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class SeoService {

    private final RestaurantService restaurantService;
    private final RestaurantRepository restaurantRepository;
    private final MenuRepository menuRepository;
    private final AppProperties properties;

    public SeoService(
            RestaurantService restaurantService,
            RestaurantRepository restaurantRepository,
            MenuRepository menuRepository,
            AppProperties properties) {
        this.restaurantService = restaurantService;
        this.restaurantRepository = restaurantRepository;
        this.menuRepository = menuRepository;
        this.properties = properties;
    }

    public String renderRestaurantSeoHtml(String slug) {
        Restaurant r = restaurantService.getPublicBySlug(slug);
        List<MenuItem> items = menuRepository.findItems(r.getId()).stream()
                .filter(i -> i.getAvailability() != MenuItemAvailability.HIDDEN)
                .toList();

        String canonical = properties.getBackendPublicUrl().replaceAll("/+$", "") + "/restaurant/" + r.getSlug();
        String frontendOrderUrl = properties.getFrontendPublicUrl().replaceAll("/+$", "") + "/public-order.html?slug=" + r.getSlug() + "&source=google";
        String title = SlugUtils.escapeHtml(r.getName()) + " — Order Online on FoodSpot";
        String desc = SlugUtils.escapeHtml(r.getDescription() != null ? r.getDescription() : "Order food online from " + r.getName() + " on FoodSpot.");
        String cuisinesJson = r.getCuisineTypes().stream()
                .map(c -> "\"" + escapeJson(c) + "\"")
                .reduce((a, b) -> a + "," + b)
                .orElse("\"Multi-Cuisine\"");

        StringBuilder menuHtml = new StringBuilder();
        for (MenuItem item : items) {
            menuHtml.append("<li><strong>").append(SlugUtils.escapeHtml(item.getName())).append("</strong>")
                    .append(" — INR ").append(item.getPrice())
                    .append(" (").append(item.getFoodType()).append(")</li>");
        }

        return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="UTF-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1.0">
                  <title>%s</title>
                  <meta name="description" content="%s">
                  <link rel="canonical" href="%s">
                  <meta property="og:title" content="%s">
                  <meta property="og:description" content="%s">
                  <meta property="og:type" content="restaurant.restaurant">
                  <meta property="og:url" content="%s">
                  <meta property="og:image" content="%s">
                  <script type="application/ld+json">
                  {
                    "@context": "https://schema.org",
                    "@type": "Restaurant",
                    "name": "%s",
                    "description": "%s",
                    "url": "%s",
                    "servesCuisine": [%s],
                    "address": {
                      "@type": "PostalAddress",
                      "streetAddress": "%s",
                      "addressLocality": "%s",
                      "addressRegion": "%s",
                      "postalCode": "%s"
                    },
                    "telephone": "%s"
                  }
                  </script>
                  <style>
                    body { font-family: system-ui, -apple-system, sans-serif; max-width: 860px; margin: 2rem auto; padding: 0 1rem; color: #1e1e24; }
                    .btn { display: inline-block; background: #c83228; color: #fff; padding: 0.75rem 1.25rem; border-radius: 8px; text-decoration: none; font-weight: 600; }
                  </style>
                </head>
                <body>
                  <header>
                    <h1>%s</h1>
                    <p>%s</p>
                    <p><strong>Address:</strong> %s, %s</p>
                    <p><a class="btn" href="%s">Order Online / View Interactive Menu</a></p>
                  </header>
                  <main>
                    <h2>Menu Highlights</h2>
                    <ul>%s</ul>
                  </main>
                </body>
                </html>
                """.formatted(
                title, desc, canonical, title, desc, canonical,
                SlugUtils.escapeHtml(r.getCoverImageUrl() != null ? r.getCoverImageUrl() : ""),
                escapeJson(r.getName()), escapeJson(r.getDescription()), canonical, cuisinesJson,
                escapeJson(r.getAddress().getFullAddress()), escapeJson(r.getAddress().getCity()),
                escapeJson(r.getAddress().getState()), escapeJson(r.getAddress().getPostalCode()),
                escapeJson(r.getContact().getPhone()),
                SlugUtils.escapeHtml(r.getName()), desc,
                SlugUtils.escapeHtml(r.getAddress().getFullAddress()), SlugUtils.escapeHtml(r.getAddress().getCity()),
                frontendOrderUrl, menuHtml.toString()
        );
    }

    public String renderSitemapXml() {
        String base = properties.getBackendPublicUrl().replaceAll("/+$", "");
        String frontendBase = properties.getFrontendPublicUrl().replaceAll("/+$", "");
        StringBuilder sb = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">\n");
        sb.append("  <url><loc>").append(frontendBase).append("/</loc></url>\n");
        sb.append("  <url><loc>").append(frontendBase).append("/restaurants.html</loc></url>\n");
        for (Restaurant r : restaurantRepository.findAll()) {
            if (r.getApprovalStatus() == RestaurantApprovalStatus.APPROVED && r.isActive()) {
                sb.append("  <url><loc>").append(base).append("/restaurant/").append(r.getSlug()).append("</loc></url>\n");
            }
        }
        sb.append("</urlset>");
        return sb.toString();
    }

    public String renderRobotsTxt() {
        String base = properties.getBackendPublicUrl().replaceAll("/+$", "");
        return "User-agent: *\nAllow: /\nSitemap: " + base + "/sitemap.xml\n";
    }

    private String escapeJson(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
