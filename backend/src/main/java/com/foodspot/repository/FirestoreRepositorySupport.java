package com.foodspot.repository;

import com.foodspot.config.FirebaseConfig;
import com.foodspot.exception.ServiceUnavailableException;
import com.google.api.core.ApiFuture;
import com.google.cloud.firestore.*;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;

@Component
public class FirestoreRepositorySupport {

    private final FirebaseConfig firebaseConfig;

    public FirestoreRepositorySupport(FirebaseConfig firebaseConfig) {
        this.firebaseConfig = firebaseConfig;
    }

    public Firestore db() {
        Firestore firestore = firebaseConfig.getFirestore();
        if (firestore == null) {
            throw new ServiceUnavailableException("Cloud Firestore is not configured. Provide Firebase service account credentials.");
        }
        return firestore;
    }

    public <T> T await(ApiFuture<T> future) {
        try {
            return future.get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Firestore operation interrupted", ex);
        } catch (ExecutionException ex) {
            throw new IllegalStateException("Firestore operation failed: " + ex.getCause().getMessage(), ex.getCause());
        }
    }

    public <T> Optional<T> getById(String collection, String id, Class<T> clazz) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        DocumentSnapshot snap = await(db().collection(collection).document(id).get());
        if (!snap.exists()) {
            return Optional.empty();
        }
        return Optional.ofNullable(snap.toObject(clazz));
    }

    public <T> Optional<T> getSubDoc(String parentCollection, String parentId, String subCollection, String docId, Class<T> clazz) {
        DocumentSnapshot snap = await(db().collection(parentCollection).document(parentId)
                .collection(subCollection).document(docId).get());
        if (!snap.exists()) {
            return Optional.empty();
        }
        return Optional.ofNullable(snap.toObject(clazz));
    }

    public void setDoc(String collection, String id, Object data) {
        await(db().collection(collection).document(id).set(data));
    }

    public void setSubDoc(String parentCollection, String parentId, String subCollection, String docId, Object data) {
        await(db().collection(parentCollection).document(parentId)
                .collection(subCollection).document(docId).set(data));
    }

    public void deleteDoc(String collection, String id) {
        await(db().collection(collection).document(id).delete());
    }

    public void deleteSubDoc(String parentCollection, String parentId, String subCollection, String docId) {
        await(db().collection(parentCollection).document(parentId)
                .collection(subCollection).document(docId).delete());
    }

    public <T> List<T> getAll(String collection, Class<T> clazz) {
        QuerySnapshot snap = await(db().collection(collection).get());
        return mapList(snap, clazz);
    }

    public <T> List<T> getWhereEqual(String collection, String field, Object value, Class<T> clazz) {
        QuerySnapshot snap = await(db().collection(collection).whereEqualTo(field, value).get());
        return mapList(snap, clazz);
    }

    public <T> List<T> getSubCollection(String parentCollection, String parentId, String subCollection, Class<T> clazz) {
        QuerySnapshot snap = await(db().collection(parentCollection).document(parentId)
                .collection(subCollection).get());
        return mapList(snap, clazz);
    }

    public <T> T runTransaction(Transaction.Function<T> fn) {
        return await(db().runTransaction(fn));
    }

    public <T> List<T> mapList(QuerySnapshot snap, Class<T> clazz) {
        List<T> list = new ArrayList<>();
        for (DocumentSnapshot doc : snap.getDocuments()) {
            T item = doc.toObject(clazz);
            if (item != null) {
                list.add(item);
            }
        }
        return list;
    }
}
