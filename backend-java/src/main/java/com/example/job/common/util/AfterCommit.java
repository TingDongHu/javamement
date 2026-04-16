package com.example.job.common.util;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.concurrent.CompletableFuture;

public final class AfterCommit {

    private AfterCommit() {}

    /** 事务提交后再异步执行（无活跃事务时立即异步执行）。 */
    public static void runAsync(Runnable task) {
        Runnable run = () -> CompletableFuture.runAsync(task);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            run.run();
                        }
                    });
        } else {
            run.run();
        }
    }
}
