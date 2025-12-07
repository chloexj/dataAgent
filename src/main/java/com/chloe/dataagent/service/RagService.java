package com.chloe.dataagent.service;

import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

@Service
public class RagService {

    public String loadKnowledge() {
        try {
            String promotion = Files.readString(Path.of("promotion.txt"));
            String policy = Files.readString(Path.of("policy.txt"));
            return promotion + "\n\n" + policy;
        } catch (IOException e) {
            return "当前无可用业务知识文档。";
        }
    }
}