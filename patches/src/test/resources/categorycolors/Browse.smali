.class public Ltest/Browse;
.super Ljava/lang/Object;

.field public endpoint:Ljava/lang/Object;
.field public static data:Ljava/lang/Object;
.field public id:Ljava/lang/String;

.method public create(Landroid/view/LayoutInflater;Landroid/view/ViewGroup;Landroid/os/Bundle;)Landroid/view/View;
    .locals 1
    iget-object v0, p0, Ltest/Browse;->endpoint:Ljava/lang/Object;
    sget-object v0, Ltest/Browse;->data:Ljava/lang/Object;
    const-string v0, "Browse Fragment was given a navigation endpoint without browse data."
    const/4 v0, 0x0
    return-object v0
.end method

.method public setEndpoint(Ljava/lang/Object;)V
    .locals 0
    iput-object p1, p0, Ltest/Browse;->endpoint:Ljava/lang/Object;
    return-void
.end method

.method public static read(Ljava/lang/Object;)Ljava/lang/String;
    .locals 1
    sget-object v0, Ltest/Browse;->data:Ljava/lang/Object;
    check-cast p0, Ltest/Browse;
    iget-object v0, p0, Ltest/Browse;->id:Ljava/lang/String;
    return-object v0
.end method

.method public search(Landroid/view/LayoutInflater;Landroid/view/ViewGroup;Landroid/os/Bundle;)Landroid/view/View;
    .locals 1
    const-string v0, "search_cache_key"
    const/4 v0, 0x0
    return-object v0
.end method
