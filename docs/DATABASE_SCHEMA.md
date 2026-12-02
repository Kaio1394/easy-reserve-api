# Schema do Banco de Dados - EasyReserve API

Este documento descreve o modelo físico completo do banco de dados relacional (PostgreSQL) gerenciado via Flyway Migrations (V1 a V12).

Visualize a versão interativa em: [docs/schema_diagram.html](schema_diagram.html)

---

## 📊 Diagrama Entidade-Relacionamento Completo (Mermaid)

```mermaid
erDiagram
    tb_workspaces ||--o{ tb_users : "possui (1:N)"
    tb_workspaces ||--o{ tb_environments : "possui (1:N)"
    tb_workspaces ||--o{ tb_workspace_modules : "habilita (1:N)"
    tb_modules ||--o{ tb_workspace_modules : "vincula (1:N)"
    tb_workspaces ||--o{ tb_environment_resources : "possui (1:N)"
    tb_environments ||--o{ tb_environment_resources : "aloca (1:N)"
    tb_environments ||--o{ tb_keys : "possui (1:N)"
    
    tb_workspaces ||--o{ tb_reservations : "pertence (1:N)"
    tb_environments ||--o{ tb_reservations : "reservado (1:N)"
    tb_keys ||--o{ tb_reservations : "chave utilizada (1:N)"
    tb_users ||--o{ tb_reservations : "solicitante (1:N)"

    tb_workspaces ||--o{ tb_reservation_histories : "auditoria (1:N)"
    tb_reservations ||--o{ tb_reservation_histories : "historico (1:N)"
    tb_environments ||--o{ tb_reservation_histories : "ambiente (1:N)"
    tb_keys ||--o{ tb_reservation_histories : "chave (1:N)"
    tb_users ||--o{ tb_reservation_histories : "operador (1:N)"

    tb_workspaces {
        UUID id PK
        VARCHAR name "NOT NULL"
        VARCHAR slug UK "NOT NULL"
        BOOLEAN active "NOT NULL DEFAULT TRUE"
        TIMESTAMP created_at "NOT NULL DEFAULT NOW()"
        TIMESTAMP updated_at "NOT NULL DEFAULT NOW()"
    }

    tb_modules {
        UUID id PK
        VARCHAR slug UK "NOT NULL"
        VARCHAR name "NULL"
        BOOLEAN active "NOT NULL DEFAULT TRUE"
        TIMESTAMP created_at "NOT NULL DEFAULT NOW()"
        TIMESTAMP updated_at "NOT NULL DEFAULT NOW()"
    }

    tb_workspace_modules {
        UUID id PK
        UUID workspace_id FK "NOT NULL"
        UUID module_id FK "NOT NULL"
        BOOLEAN active "NOT NULL DEFAULT TRUE"
        TIMESTAMP created_at "NOT NULL DEFAULT NOW()"
        TIMESTAMP updated_at "NOT NULL DEFAULT NOW()"
    }

    tb_users {
        UUID id PK
        UUID workspace_id FK "NOT NULL"
        VARCHAR name "NOT NULL"
        VARCHAR username UK "NOT NULL"
        VARCHAR email UK "NOT NULL"
        VARCHAR password "NOT NULL"
        VARCHAR phone "NULL"
        VARCHAR cpf "NULL"
        VARCHAR role "NOT NULL"
        BOOLEAN active "NOT NULL DEFAULT TRUE"
        TIMESTAMP created_at "NOT NULL DEFAULT NOW()"
        TIMESTAMP updated_at "NOT NULL DEFAULT NOW()"
    }

    tb_environments {
        UUID id PK
        UUID workspace_id FK "NOT NULL"
        VARCHAR name "NOT NULL"
        VARCHAR description "NULL"
        INTEGER capacity "NULL"
        BOOLEAN active "NOT NULL DEFAULT TRUE"
        TIMESTAMP created_at "NOT NULL DEFAULT NOW()"
        TIMESTAMP updated_at "NOT NULL DEFAULT NOW()"
    }

    tb_environment_resources {
        UUID id PK
        UUID workspace_id FK "NOT NULL"
        UUID environment_id FK "NULL"
        VARCHAR name "NOT NULL"
        INTEGER quantity "NULL"
        DOUBLE_PRECISION weight "NOT NULL DEFAULT 1.0"
        BOOLEAN operational "NOT NULL DEFAULT TRUE"
        BOOLEAN active "NOT NULL DEFAULT TRUE"
        TIMESTAMP created_at "NOT NULL DEFAULT NOW()"
        TIMESTAMP updated_at "NOT NULL DEFAULT NOW()"
    }

    tb_keys {
        UUID id PK
        UUID environment_id FK "NOT NULL"
        VARCHAR code "NOT NULL"
        BOOLEAN available "NOT NULL DEFAULT TRUE"
        BOOLEAN active "NOT NULL DEFAULT TRUE"
        TIMESTAMP created_at "NOT NULL DEFAULT NOW()"
        TIMESTAMP updated_at "NOT NULL DEFAULT NOW()"
    }

    tb_reservations {
        UUID id PK
        UUID workspace_id FK "NOT NULL"
        UUID environment_id FK "NOT NULL"
        UUID key_id FK "NOT NULL"
        UUID user_id FK "NOT NULL"
        VARCHAR purpose "NULL"
        TIMESTAMP start_time "NOT NULL DEFAULT NOW()"
        TIMESTAMP end_time "NULL"
        VARCHAR status "NOT NULL DEFAULT ACTIVE"
        BOOLEAN active "NOT NULL DEFAULT TRUE"
        TIMESTAMP created_at "NOT NULL DEFAULT NOW()"
        TIMESTAMP updated_at "NOT NULL DEFAULT NOW()"
    }

    tb_reservation_histories {
        UUID id PK
        UUID workspace_id FK "NOT NULL"
        UUID reservation_id FK "NULL"
        UUID environment_id FK "NOT NULL"
        UUID key_id FK "NOT NULL"
        UUID user_id FK "NOT NULL"
        VARCHAR action "NOT NULL"
        VARCHAR purpose "NULL"
        TIMESTAMP start_time "NOT NULL"
        TIMESTAMP end_time "NULL"
        VARCHAR status "NOT NULL"
        VARCHAR notes "NULL"
        BOOLEAN active "NOT NULL DEFAULT TRUE"
        TIMESTAMP created_at "NOT NULL DEFAULT NOW()"
        TIMESTAMP updated_at "NOT NULL DEFAULT NOW()"
    }
```

---

## 🗄️ Estrutura das Tabelas

### 1. `tb_workspaces`
Tenant raiz do sistema multi-tenant (escola, organização, campus).

| Coluna | Tipo | Restrições | Descrição |
| :--- | :--- | :--- | :--- |
| `id` | `UUID` | `PK`, `DEFAULT gen_random_uuid()` | Identificador único |
| `name` | `VARCHAR(255)` | `NOT NULL` | Nome do espaço de trabalho |
| `slug` | `VARCHAR(255)` | `NOT NULL`, `UNIQUE` | Slug para rotas amigáveis |
| `active` | `BOOLEAN` | `NOT NULL`, `DEFAULT TRUE` | Status ativo/inativo |
| `created_at`| `TIMESTAMP` | `NOT NULL`, `DEFAULT NOW()` | Data de criação |
| `updated_at`| `TIMESTAMP` | `NOT NULL`, `DEFAULT NOW()` | Data de última atualização |

---

### 2. `tb_modules` & `tb_workspace_modules`
Catálogo de recursos e recursos ativados por organização.

- **`tb_modules`**: Define os módulos base do SaaS (`MOD-01` a `MOD-07`).
- **`tb_workspace_modules`**: Tabela pivô de habilitação por workspace.

---

### 3. `tb_users`
Armazena credenciais e perfis (`OWNER`, `ADMIN`, `COMMON`) vinculados a um Workspace.

---

### 4. `tb_environments` & `tb_environment_resources`
Salas de aula, laboratórios, auditórios e o inventário de recursos físicos associados.

- `tb_environment_resources` possui contagem (`quantity`) e ponderação de peso (`weight`).

---

### 5. `tb_keys`
Chaves físicas associadas aos ambientes. Possui indicador de disponibilidade imediata (`available`).

---

### 6. `tb_reservations` & `tb_reservation_histories`
Controle operacional e rastreabilidade:
- **`tb_reservations`**: Reservas correntes e ativas com status (`ACTIVE`, `COMPLETED`, `CANCELLED`).
- **`tb_reservation_histories`**: Trilha de auditoria cronológica das ações realizadas.
