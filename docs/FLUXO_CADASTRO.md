# 📋 Fluxo de Cadastro - EasyReserve API

Este documento detalha o funcionamento completo do processo de cadastro (**onboarding**) e gestão de usuários no **EasyReserve**, explicando a arquitetura multi-tenant, os endpoints envolvidos, as regras de negócio, a persistência no banco de dados e a segurança.

Acompanhe o diagrama visual em alta definição gerado em: [docs/fluxo_cadastro.svg](fluxo_cadastro.svg).

---

## 🖼️ Visão Geral do Fluxo

```mermaid
sequenceDiagram
    autonumber
    actor Cliente as Usuário / Organização
    participant API as EasyReserve API (/auth/register)
    participant Service as AuthServiceImpl
    participant DB as PostgreSQL (Transação @Transactional)
    participant JWT as JwtService

    Cliente->>API: POST /api/v1/auth/register (dados do Workspace e do Usuário)
    API->>Service: register(RegisterRequestDto)

    rect rgb(30, 41, 59)
        Note over Service,DB: Fase 1: Validações de Unicidade
        Service->>DB: Verifica se workspaceSlug já existe
        Service->>DB: Verifica se username já existe
        Service->>DB: Verifica se email já existe
    end

    alt Algum dado já existir
        Service-->>Cliente: Retorna HTTP 409 Conflict (WorkspaceAlreadyExists, UserAlreadyExists ou UserAlreadyExistWithEmail)
    else Tudo válido
        rect rgb(21, 29, 48)
            Note over Service,DB: Fase 2: Persistência Relacional
            Service->>DB: INSERT tb_workspaces (name, slug, active=true)
            Service->>DB: INSERT tb_workspace_modules (vincula módulos ativos ao workspace)
            Service->>DB: INSERT tb_users (role=OWNER, BCrypt(password), active=true)
        end

        Service->>JWT: generate(user)
        JWT-->>Service: Token JWT gerado
        Service-->>Cliente: Retorna HTTP 200/201 OK + Workspace + User + Token JWT
    end
```

---

## 1. Cadastro Inicial de Organização (Self-Service Onboarding)

O EasyReserve é uma plataforma **multi-tenant**. Cada cliente (escola, universidade, secretaria, empresa) possui o seu próprio espaço de trabalho (**Workspace**).

O endpoint `/api/v1/auth/register` é **público** e permite que uma instituição se cadastre de forma autônoma. O primeiro usuário que realiza o cadastro torna-se automaticamente o **Proprietário (`OWNER`)** do workspace.

### 📌 Endpoint
- **Método**: `POST`
- **URL**: `/api/v1/auth/register`
- **Autenticação**: Nenhuma (Rota pública)

### 📥 Payload de Exemplo (Requisição)

```json
{
  "workspaceName": "Escola Estadual Santos Dumont",
  "workspaceSlug": "ee-santos-dumont",
  "name": "Maria Silva Santos",
  "username": "maria.santos",
  "password": "SenhaSegura@2026",
  "email": "maria.santos@educacao.sp.gov.br",
  "phone": "(11) 98765-4321",
  "cpf": "123.456.789-00",
  "moduleIds": []
}
```

#### Descrição dos Campos:
| Campo | Tipo | Obrigatório | Descrição / Regra |
| :--- | :--- | :--- | :--- |
| `workspaceName` | String | Sim | Nome oficial da instituição ou filial (máx. 255 chars). |
| `workspaceSlug` | String | Sim | Identificador único em formato slug (ex: `ee-santos-dumont`). Usado em URLs amigáveis. |
| `name` | String | Sim | Nome completo do usuário administrador responsável. |
| `username` | String | Sim | Nome de usuário único para login no sistema. |
| `password` | String | Sim | Senha do usuário (mínimo de 6 caracteres). Armazenada como hash BCrypt. |
| `email` | String | Sim | E-mail corporativo ou institucional único. |
| `phone` | String | Não | Telefone de contato (máx. 50 chars). |
| `cpf` | String | Não | CPF do responsável (máx. 20 chars). |
| `moduleIds` | Array[UUID] | Não | Lista de módulos a ativar. Se omitido ou vazio, o sistema ativa **todos os módulos ativos** do sistema automaticamente. |

---

## 2. O que acontece nos bastidores (Lógica de Negócio)

Ao receber a requisição, o método `AuthServiceImpl.register()` executa os seguintes passos protegidos por `@Transactional`:

```mermaid
flowchart TD
    A([Início: POST /auth/register]) --> B{Slug do Workspace<br/>já existe?}
    B -- Sim --> B1[Lança WorkspaceAlreadyExistsException - 409]
    B -- Não --> C{Username<br/>já existe?}
    C -- Sim --> C1[Lança UserAlreadyExistsException - 409]
    C -- Não --> D{E-mail<br/>já existe?}
    D -- Sim --> D1[Lança UserAlreadyExistWithEmailException - 409]
    
    D -- Não --> E[Salva tb_workspaces com active=true]
    E --> F[Identifica módulos do SaaS]
    F --> G[Cria vínculos na tb_workspace_modules]
    G --> H[Gera Hash BCrypt da senha do usuário]
    H --> I[Salva tb_users com role=OWNER]
    I --> J[Gera Token JWT com claims de usuário e workspace]
    J --> K([Retorna RegisterResponseDto com Token])
```

### Regras de Negócio e Segurança:
1. **Unicidade Estrita**: O `workspaceSlug`, `username` e `email` não podem colidir com nenhum registro existente.
2. **Criptografia de Senhas**: A senha pura nunca é salva no banco. É codificada com **BCrypt** antes de qualquer gravação.
3. **Papel de Dono (`Role.OWNER`)**: O criador ganha permissões completas sobre o workspace, podendo gerenciar usuários, ambientes e chaves.
4. **Vínculo Automático de Módulos**: Os módulos contratados ou padrão da plataforma são automaticamente vinculados ao novo workspace em `tb_workspace_modules`.
5. **Login Imediato**: O endpoint já devolve o **JWT** com validade de 24 horas, dispensando que o usuário tenha que fazer uma segunda chamada de login para começar a usar a plataforma.

### 📤 Payload de Sucesso (Resposta - HTTP 200/201)

```json
{
  "workspace": {
    "id": "e3a89e17-6ff9-493d-9d41-c7d67b84eb43",
    "name": "Escola Estadual Santos Dumont",
    "slug": "ee-santos-dumont",
    "active": true,
    "createdAt": "2026-11-10T22:56:00Z",
    "updatedAt": "2026-11-10T22:56:00Z"
  },
  "user": {
    "id": "a5d09b63-c7e1-4569-8bc3-3bbfd9b9d31e",
    "name": "Maria Silva Santos",
    "username": "maria.santos",
    "email": "maria.santos@educacao.sp.gov.br",
    "phone": "(11) 98765-4321",
    "cpf": "123.456.789-00",
    "role": "OWNER",
    "active": true
  },
  "token": "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJtYXJpYS5zYW50b3MiLCJpZCI6ImE1ZDA5YjYz...",
  "expiresIn": 86400000
}
```

---

## 3. Cadastro de Novos Membros no Workspace (Colaboradores / Professores)

Uma vez criado o workspace, novos servidores, colaboradores ou professores **não** utilizam o endpoint público de register, e sim a API de gerenciamento de usuários internos:

- **Endpoint**: `POST /api/v1/users`
- **Cabeçalho**: `Authorization: Bearer <token_do_owner_ou_admin>`
- **Permissão mínima**: Usuários com perfil `OWNER` ou `ADMIN`.

### Payload para Criar Usuário Interno:
```json
{
  "workspaceId": "e3a89e17-6ff9-493d-9d41-c7d67b84eb43",
  "name": "Prof. Roberto Almeida",
  "username": "roberto.almeida",
  "password": "SenhaProfessor@123",
  "email": "roberto.almeida@educacao.sp.gov.br",
  "phone": "(11) 97777-6666",
  "cpf": "333.444.555-66",
  "role": "COMMON"
}
```

### Perfis de Usuário no EasyReserve:
| Perfil (Role) | Descrição e Permissões |
| :--- | :--- |
| **`OWNER`** | Criador do workspace. Controle administrativo irrestrito, faturamento e configurações globais. |
| **`ADMIN`** | Administradores da instituição. Podem cadastrar e gerenciar salas, chaves, reservas e outros usuários. |
| **`COMMON`** | Usuários finais (ex: professores, instrutores). Podem visualizar ambientes disponíveis e solicitar reservas/chaves. |

---

## 4. Estrutura do Banco de Dados Envolvida

As seguintes tabelas do PostgreSQL são alimentadas no cadastro:

```
[tb_workspaces] (Espaço da instituição)
       │
       ├────< (1:N) >──── [tb_workspace_modules] (Módulos ativos)
       │
       └────< (1:N) >──── [tb_users] (Usuários com BCrypt e Role)
```

1. **`tb_workspaces`**: Armazena o registro mestre do inquilino (ID, Nome, Slug, Status).
2. **`tb_workspace_modules`**: Tabela pivô que define quais módulos da aplicação estão habilitados para aquele workspace.
3. **`tb_users`**: Registra as credenciais, dados pessoais, role (`OWNER`, `ADMIN`, `COMMON`) e chave estrangeira `workspace_id`.
