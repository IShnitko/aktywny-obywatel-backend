package pl.edu.pwr.io.storage;

import java.io.InputStream;

/**
 * Port magazynu obiektów dla załączników zgłoszeń (wzorzec porty i adaptery, rozdz. 4).
 * Adapter produkcyjny: MinIO; adapter deweloperski: lokalny dysk (gdy MinIO niedostępne).
 */
public interface AttachmentStorage {

    /** Zapisuje plik pod podanym kluczem (np. „complaint-6/uuid-foto.jpg”). */
    void store(String objectKey, InputStream content, long size, String contentType);

    /** Zwraca strumień pliku po kluczu. */
    InputStream fetch(String objectKey);

    /** Usuwa plik po kluczu (brak pliku nie jest błędem). */
    void remove(String objectKey);
}
