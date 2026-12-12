package com.alial.duelmetrics.api;

import com.alial.duelmetrics.api.dto.YgoCardData;
import com.alial.duelmetrics.api.dto.YgoCardResponse;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class YgoCardClient {

    private static final long THEOREALIZE_ID = 48739627L;

    // Explicit, verified artwork alias.
    private static final Map<Long, Long> ID_ALIASES = Map.of(
            18144508L, 18144506L
    );

    private final RestClient restClient;

    public YgoCardClient(RestClient.Builder builder) {
        this.restClient = builder
                .baseUrl("https://db.ygoprodeck.com")
                .build();
    }

    public YgoCardData getCardById(long cardId) {
        return getCardsByIds(List.of(cardId)).getFirst();
    }

    public List<YgoCardData> getCardsByIds(List<Long> cardIds) {
        if (cardIds == null || cardIds.isEmpty()) {
            throw new IllegalArgumentException(
                    "At least one card ID is required."
            );
        }

        List<Long> requestedIds = cardIds.stream()
                .distinct()
                .toList();

        List<Long> apiIds = requestedIds.stream()
                .filter(id -> id != THEOREALIZE_ID)
                .map(id -> ID_ALIASES.getOrDefault(id, id))
                .distinct()
                .toList();

        Map<Long, YgoCardData> returnedById =
                new LinkedHashMap<>();

        if (!apiIds.isEmpty()) {
            String joinedIds = apiIds.stream()
                    .map(String::valueOf)
                    .collect(Collectors.joining(","));

            for (YgoCardData card : fetchCards("id", joinedIds)) {
                returnedById.put(card.id(), card);
            }
        }

        YgoCardData theorealize = null;

        if (requestedIds.contains(THEOREALIZE_ID)) {
            theorealize = fetchCards("name", "Theorealize")
                    .stream()
                    .filter(card ->
                            "Theorealize".equalsIgnoreCase(card.name()))
                    .findFirst()
                    .orElseThrow(() -> new CardLookupException(
                            "The card provider could not resolve "
                                    + "Theorealize correctly."
                    ));
        }

        List<YgoCardData> result = new ArrayList<>();

        for (long requestedId : requestedIds) {
            YgoCardData card;

            if (requestedId == THEOREALIZE_ID) {
                card = theorealize;
            } else {
                long lookupId = ID_ALIASES.getOrDefault(
                        requestedId,
                        requestedId
                );

                card = returnedById.get(lookupId);
            }

            if (card == null) {
                throw new CardLookupException(
                        "Card information was not found for ID "
                                + requestedId
                                + ". Try exporting the deck "
                                + "with standard card artwork."
                );
            }

            // Keep the original .ydk ID so controller lookups
            // and submitted role tags continue to match.
            result.add(new YgoCardData(
                    requestedId,
                    card.name(),
                    card.type(),
                    card.desc(),
                    card.cardImages()
            ));
        }

        return List.copyOf(result);
    }

    private List<YgoCardData> fetchCards(
            String parameter,
            String value
    ) {
        YgoCardResponse response;

        try {
            response = restClient
                    .get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v7/cardinfo.php")
                            .queryParam(parameter, "{value}")
                            .build(value))
                    .retrieve()
                    .body(YgoCardResponse.class);

        } catch (RestClientException exception) {
            throw new CardLookupException(
                    "Could not load card information for "
                            + parameter + "=" + value
                            + ". The card provider may be unavailable "
                            + "or may not recognize this lookup.",
                    exception
            );
        }

        if (response == null
                || response.data() == null
                || response.data().isEmpty()) {
            throw new CardLookupException(
                    "The card provider returned no cards for "
                            + parameter + "=" + value + "."
            );
        }

        return response.data();
    }

    public static class CardLookupException
            extends IllegalStateException {

        public CardLookupException(String message) {
            super(message);
        }

        public CardLookupException(
                String message,
                Throwable cause
        ) {
            super(message, cause);
        }
    }
}
