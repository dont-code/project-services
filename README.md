![image](https://dont-code.net/assets/logo-shadow-squared.png)
## What is it for ?

These services manage the dont-code projects: Saving, Loading, Searching...
They are part of the [dont-code](https://dont-code.net) no-code / low-code platform enabling you to quickly produce your very own application.

## What is it ?
These services are developed in [Quarkus](https://quarkus.io) and uses a [Mongo](https://mongodb.com) database to store the project information.

## How is it working ?
Project services are just Rest Services using Quarkus RestEasy Reactive and Mongo Reactive

## API

Projects are versioned: each version is stored as its own document and all versions of a project share a stable `projectId`. Exactly one version is active, and the default endpoints return it. Documents created before versioning have no version fields and are treated as the active version 1.

- `GET /project` – active version of every project
- `GET /project/{projectName}` – active version of this project
- `GET /project/{projectName}/versions` – every version of this project, newest first
- `PUT /project/{projectName}/versions/{version}/activate` – make an existing version the active one (previous active version is deactivated)
- `POST /project` – create a project (version 1, active)
- `PUT /project/{projectName}` – create a new active version from the posted document; previous versions are kept but deactivated
- `DELETE /project/{projectName}` – delete the project and all its versions

## Repository configuration API

Repository configurations (the same documents as `assets/config/*.json` in the host app) can also be stored in Mongo, one document per repository name. The shared Java beans are defined in `core/java` under `net.dontcode.core.repository`: `DontCodeRepositoryModel`, `DontCodePluginModel` and `DontCodePluginInfoModel`.

- `GET /repository` – list repository configurations
- `GET /repository/{repositoryName}` – get one repository configuration (`404` when absent)
- `PUT /repository/{repositoryName}` – create or replace a repository configuration
- `DELETE /repository/{repositoryName}` – delete a repository configuration

Plugins of a repository can be managed independently:

- `POST /repository/{repositoryName}/plugins` – add a plugin (`409` if its `id` already exists)
- `PUT /repository/{repositoryName}/plugins/{pluginId}` – replace/update a plugin (`404` if absent)
- `DELETE /repository/{repositoryName}/plugins/{pluginId}` – remove a plugin (`404` if absent)

The same endpoints are also exposed under `/project/repository` so the host app can use the existing `/api/project` YunoHost proxy route. All endpoints accept the optional `DbName` header to select the Mongo database. The host application tries `GET /api/project/repository/{repositoryName}` first and falls back to its local `assets/config/{repositoryName}.json` file when the API returns `404` or is unavailable.

## How to build it ?
This project is a standard maven project:

1. Installing

   Download and Install [Maven](https://maven.org) if necessary.

   Download and Install a local [Mongo database](https://mongodb.com) if you want to run tests
   
   - You can define environment variable `_TEST_QUARKUS_MONGODB_PROJECTS_CONNECTION_STRING` to an existing mongodb if you want to override the default 'mongodb://localhost:27017' connection url during the test.
   - You can define environment variable `_DEV_QUARKUS_MONGODB_PROJECTS_CONNECTION_STRING` to an existing mongodb if you want to override the default 'mongodb://localhost:27017' connection url during the development.

2. Running tests

   `mvn test`

3. Building

   `mvn package` to produce the Uber Jar project-services-runner.jar
   
4. Running in dev mode enabling lib coding

   `mvn quarkus:dev` to start the services

   `http://localhost:8083` to access the homepage

4. Running in production mode

   `java -jar target/project-services-runner.jar`

   The AI application generation system prompt is **not packaged in the runner jar**. It is read once at startup from `ai-app-manager.md` (relative to the working directory). The release bundle ships this file next to the services, and YunoHost deploys it as a replaceable file. To use another location, set `ai-app-manager-prompt-file` (or the environment variable `AI_APP_MANAGER_PROMPT_FILE`) to the absolute path of a markdown file, then restart the service after replacing it.

## Thank you

This project was generated using [Quarkus io generator](https://code.quarkus.io/).
