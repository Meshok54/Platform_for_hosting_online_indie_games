package ru.vlsu.myng.dto;

import java.util.List;

public record CollectionDetails(Integer id, String name, List<GameItem> games) {
    public record GameItem(Integer id, String name, String base64Image) {}
}
