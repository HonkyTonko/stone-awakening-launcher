package com.stoneawakening.launcher.model;

/**
 * Аккаунт игрока. Для онлайн-входа содержит токен Stone Awakening Accounts API, для оффлайн-входа — token "0".
 */
public record Account(
        String username,
        String uuid,
        String accessToken,
        String accountType,
        String skinHeadUrl,
        String skinTextureUrl,
        String login,
        boolean offline) {

    public Account {
        username = username == null ? "" : username;
        uuid = uuid == null ? "" : uuid;
        accessToken = accessToken == null ? "" : accessToken;
        accountType = accountType == null ? (offline ? "offline" : "online") : accountType;
        skinHeadUrl = skinHeadUrl == null ? "" : skinHeadUrl;
        skinTextureUrl = skinTextureUrl == null ? "" : skinTextureUrl;
        login = login == null ? username : login;
    }

    public String uuidWithoutDashes() {
        return uuid.replace("-", "").toLowerCase();
    }

    public Account withProfile(String name, String newUuid, String headUrl, String textureUrl) {
        return new Account(
                name == null || name.isBlank() ? username : name,
                newUuid == null || newUuid.isBlank() ? uuid : newUuid,
                accessToken,
                accountType,
                headUrl == null ? skinHeadUrl : headUrl,
                textureUrl == null ? skinTextureUrl : textureUrl,
                login,
                offline);
    }
}
