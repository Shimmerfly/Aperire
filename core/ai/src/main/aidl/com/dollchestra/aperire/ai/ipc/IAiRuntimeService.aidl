package com.dollchestra.aperire.ai.ipc;

import com.dollchestra.aperire.ai.ipc.AiAudioTransferResult;

interface IAiRuntimeService {
    int getProtocolVersion();
    String getStatusJson();
    boolean loadTtsModel(String manifestJson, String modelDirPath);
    void unloadTtsModel();
    String listTtsVoicesJson();
    AiAudioTransferResult synthesizeTts(String text, int speakerId, float speed);
    boolean loadEmbeddingModel(String manifestJson, String modelDirPath);
    void unloadEmbeddingModel();
    float[] embedText(String text);
}
