package com.athleticaos.backend.dtos.player;

/**
 * CSV bytes for a player list export, with the number of player rows written.
 */
public record PlayerExportResult(byte[] csv, int rowCount) {
}
