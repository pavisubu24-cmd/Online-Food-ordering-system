FOODIE - ONLINE FOOD ORDERING SYSTEM (JAVA)

This version is prepared for Render and has NO src folder or nested project folders.
The ZIP contains only root-level files:
- Main.java
- Dockerfile
- render.yaml
- README.txt

LOCAL RUN:
1. Install JDK 17.
2. Open a terminal in this extracted folder.
3. Run: javac Main.java
4. Run: java Main
5. Open http://localhost:8080

RENDER DEPLOYMENT:
1. Upload/push these files to the ROOT of a GitHub repository.
2. In Render, choose New + -> Web Service and connect the repository.
3. Select Docker as the runtime if prompted. Render will use the Dockerfile.
4. Do not set a Root Directory such as src. Leave Root Directory blank.
5. Deploy.

FEATURES:
- Food menu
- Add to cart
- Update quantity and remove items
- Cart total
- Customer delivery form
- Place order and confirmation
- Recent orders list

IMPORTANT:
This is a beginner/demo version. Cart and orders are stored in memory and reset when the server restarts or redeploys. Add a persistent database before using it for real customers. It does not process real payments.
