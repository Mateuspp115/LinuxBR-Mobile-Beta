package com.linuxbr.mobile.ui

import com.linuxbr.mobile.runtime.RuntimeHealth
import com.linuxbr.mobile.runtime.RuntimeOperationStage
import com.linuxbr.mobile.runtime.RuntimeOperationState

enum class SetupSurfaceState {
    READY,
    IN_PROGRESS,
    RECOVERABLE_ERROR,
    BLOCKED,
}

data class SetupSurfaceModel(
    val state: SetupSurfaceState,
    val title: String,
    val detail: String,
    val progressFraction: Float,
    val indeterminate: Boolean,
    val canRetry: Boolean,
)

object SetupSurfaceStateMapper {
    fun resolve(
        health: RuntimeHealth,
        driverReady: Boolean,
        operation: RuntimeOperationState?,
    ): SetupSurfaceModel {
        if (health.ready && driverReady) {
            return SetupSurfaceModel(
                SetupSurfaceState.READY,
                "Sistema pronto",
                "PRoot, rootfs, armazenamento compartilhado e perfil gráfico estão preparados.",
                1f,
                false,
                false,
            )
        }
        if (operation?.stage == RuntimeOperationStage.FAILED) {
            return SetupSurfaceModel(
                SetupSurfaceState.RECOVERABLE_ERROR,
                "A instalação precisa de atenção",
                operation.message.ifBlank { health.diagnosis },
                operation.progressFraction,
                operation.totalBytes <= 0L,
                true,
            )
        }
        if (operation != null && operation.stage !in setOf(RuntimeOperationStage.IDLE, RuntimeOperationStage.READY)) {
            return SetupSurfaceModel(
                SetupSurfaceState.IN_PROGRESS,
                "Preparando o ambiente",
                operation.message.ifBlank { health.diagnosis },
                operation.progressFraction,
                operation.totalBytes <= 0L,
                false,
            )
        }
        return SetupSurfaceModel(
            SetupSurfaceState.BLOCKED,
            "Preparação necessária",
            health.diagnosis,
            0f,
            false,
            false,
        )
    }
}

data class FutureSurface(
    val id: String,
    val title: String,
    val description: String,
)

object FutureSurfaceCatalog {
    val environmentOperations = listOf(
        FutureSurface(
            "backup-restore",
            "Backup e restauração",
            "A área está preparada para exibir pontos de restauração e o estado das operações persistentes.",
        ),
        FutureSurface(
            "performance-profile",
            "Perfil de desempenho",
            "Reservado para regras de CPU, memória e diagnóstico de desempenho baseadas no ambiente ativo.",
        ),
        FutureSurface(
            "runtime-diagnostics",
            "Diagnóstico avançado",
            "Reservado para consolidar verificações de gráficos, compatibilidade e saúde de componentes opcionais.",
        ),
    )
}
