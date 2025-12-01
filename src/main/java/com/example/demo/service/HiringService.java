package com.example.demo.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import com.example.demo.dto.WebhookRequest;
import com.example.demo.dto.WebhookResponse;

import java.util.HashMap;
import java.util.Map;

@Service
public class HiringService {

    private final RestTemplate restTemplate;

    @Value("${bfh.base-url}")
    private String baseUrl;

    @Value("${bfh.stack}")
    private String stack;

    @Value("${bfh.name}")
    private String candidateName;

    @Value("${bfh.reg-no}")
    private String regNo;

    @Value("${bfh.email}")
    private String email;

    public HiringService(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    public void startFlow() {
        System.out.println("=== BFH Qualifier Flow Started ===");

        WebhookResponse response = generateWebhook();

        if (response == null || response.getAccessToken() == null) {
            System.err.println("Failed to get accessToken from generateWebhook response.");
            return;
        }

        System.out.println("Received webhook URL: " + response.getWebhook());
        System.out.println("Received accessToken: " + response.getAccessToken());

        String finalSqlQuery = buildFinalSqlQuery();

        // Use the webhook URL from the response
        submitFinalQuery(response.getWebhook(), response.getAccessToken(), finalSqlQuery);

        System.out.println("=== BFH Qualifier Flow Finished ===");
    }

    private WebhookResponse generateWebhook() {
        String url = baseUrl + "/generateWebhook/" + stack;
        System.out.println("Calling generateWebhook: " + url);

        WebhookRequest request = new WebhookRequest(candidateName, regNo, email);

        try {
            ResponseEntity<WebhookResponse> responseEntity = restTemplate.postForEntity(url, request,
                    WebhookResponse.class);

            if (responseEntity.getStatusCode().is2xxSuccessful()) {
                return responseEntity.getBody();
            } else {
                System.err.println("generateWebhook failed with status: " + responseEntity.getStatusCode());
            }
        } catch (Exception ex) {
            System.err.println("Error calling generateWebhook: " + ex.getMessage());
        }
        return null;
    }

    private String buildFinalSqlQuery() {
        return "WITH emp_totals AS (\n" +
                "    SELECT\n" +
                "        d.DEPARTMENT_NAME,\n" +
                "        e.EMP_ID,\n" +
                "        CONCAT(e.FIRST_NAME, ' ', e.LAST_NAME) AS EMPLOYEE_NAME,\n" +
                "        TIMESTAMPDIFF(YEAR, e.DOB, CURDATE()) AS AGE,\n" +
                "        SUM(p.AMOUNT) AS SALARY\n" +
                "    FROM EMPLOYEE e\n" +
                "    JOIN DEPARTMENT d\n" +
                "        ON e.DEPARTMENT = d.DEPARTMENT_ID\n" +
                "    JOIN PAYMENTS p\n" +
                "        ON p.EMP_ID = e.EMP_ID\n" +
                "    WHERE DAY(p.PAYMENT_TIME) <> 1\n" +
                "    GROUP BY\n" +
                "        d.DEPARTMENT_NAME,\n" +
                "        e.EMP_ID,\n" +
                "        e.FIRST_NAME,\n" +
                "        e.LAST_NAME,\n" +
                "        e.DOB\n" +
                "),\n" +
                "ranked AS (\n" +
                "    SELECT\n" +
                "        DEPARTMENT_NAME,\n" +
                "        EMPLOYEE_NAME,\n" +
                "        AGE,\n" +
                "        SALARY,\n" +
                "        ROW_NUMBER() OVER (\n" +
                "            PARTITION BY DEPARTMENT_NAME\n" +
                "            ORDER BY SALARY DESC\n" +
                "        ) AS rn\n" +
                "    FROM emp_totals\n" +
                ")\n" +
                "SELECT\n" +
                "    DEPARTMENT_NAME,\n" +
                "    SALARY,\n" +
                "    EMPLOYEE_NAME,\n" +
                "    AGE\n" +
                "FROM ranked\n" +
                "WHERE rn = 1\n" +
                "ORDER BY DEPARTMENT_NAME;";

    }

    private void submitFinalQuery(String webhookUrl, String accessToken, String finalSqlQuery) {
        System.out.println("Submitting final query to: " + webhookUrl);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        headers.set(HttpHeaders.AUTHORIZATION, accessToken);

        Map<String, String> body = new HashMap<>();
        body.put("finalQuery", finalSqlQuery);

        HttpEntity<Map<String, String>> entity = new HttpEntity<>(body, headers);

        try {
            ResponseEntity<String> response = restTemplate.postForEntity(webhookUrl, entity, String.class);

            System.out.println("Submission status: " + response.getStatusCode());
            System.out.println("Submission body: " + response.getBody());
        } catch (Exception ex) {
            System.err.println("Error submitting final query: " + ex.getMessage());
        }
    }
}
