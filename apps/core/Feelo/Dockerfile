FROM mcr.microsoft.com/dotnet/sdk:10.0 AS build
WORKDIR /repo/apps/core/Feelo

COPY contracts /repo/contracts
COPY apps/core/Feelo/API/*.csproj ./API/
COPY apps/core/Feelo/App/*.csproj ./App/
COPY apps/core/Feelo/Infrastructure/*.csproj ./Infrastructure/
COPY apps/core/Feelo/Domain/*.csproj ./Domain/

RUN dotnet restore API/API.csproj

COPY apps/core/Feelo/API/. ./API/
COPY apps/core/Feelo/App/. ./App/
COPY apps/core/Feelo/Infrastructure/. ./Infrastructure/
COPY apps/core/Feelo/Domain/. ./Domain/

WORKDIR /repo/apps/core/Feelo/API
RUN dotnet publish -c Release -o /app/publish

FROM mcr.microsoft.com/dotnet/aspnet:10.0 AS runtime
WORKDIR /app
COPY --from=build /app/publish ./
ENTRYPOINT ["dotnet", "API.dll"]
